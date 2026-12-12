package com.tifloacosta.nativeprototype

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Attach the exact editorial HTML bytes, never the URL or extracted text. */
internal object NativeResourceShare {
    suspend fun share(context: Context, item: CatalogItem, language: String) {
        val url = item.readerUrl
        require(NativeOfflineResources.acceptedUrl(url))
        val bytes = NativeOfflineResources(context.applicationContext).documentBytes(url)
        val file = withContext(Dispatchers.IO) {
            val root = File(context.cacheDir, "shared-resources")
            val directory = File(root, UUID.randomUUID().toString())
            if (!directory.mkdirs()) throw IOException("Cannot prepare attachment")
            try {
                File(directory, NativeOfflineResources.shareFilename(url)).apply { writeBytes(bytes) }
            } catch (error: Exception) {
                directory.deleteRecursively()
                throw error
            }
        }
        try {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".readerprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/html"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(context.contentResolver, file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_SUBJECT, item.title)
            }
            // Keep the private cache file available for the receiving app.
            context.startActivity(Intent.createChooser(send, OfflineResourceText.get(language, "share")))
        } catch (error: Exception) {
            withContext(Dispatchers.IO) { file.parentFile?.deleteRecursively() }
            throw error
        }
    }
}

@Composable
internal fun NativeResourceShareButton(item: CatalogItem, language: String) {
    if (!NativeOfflineResources.acceptedUrl(item.readerUrl)) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember(item.id) { mutableStateOf(false) }
    var status by remember(item.id) { mutableStateOf("") }
    TextButton(enabled = !busy, onClick = {
        busy = true
        status = OfflineResourceText.get(language, "sharing")
        scope.launch {
            try {
                NativeResourceShare.share(context, item, language)
                status = ""
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                status = OfflineResourceText.get(language, "shareError")
            } finally { busy = false }
        }
    }) { Text(OfflineResourceText.get(language, "share")) }
    if (status.isNotEmpty()) Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

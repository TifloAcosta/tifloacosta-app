package com.tifloacosta.nativeprototype

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class AccountVideoState(
    val subscribed: Boolean? = null,
    val rating: String? = null
)

/**
 * Uses TifloAcosta's existing YouTube Worker; OAuth happens in the external
 * browser, never in an embedded WebView. Google password and refresh token
 * remain outside this app. Only a short-lived encrypted service ticket is stored.
 */
class NativeYouTubeAccount(private val context: Context) {
    companion object {
        const val BASE = "https://youtube-auth.tifloacosta.com"
        private const val CALLBACK_SCHEME = "tifloacosta"
        private const val KEY_ALIAS = "tifloacosta-native-youtube"
        private const val PREFS = "youtube-native-private"
        private const val TOKEN_KEY = "encrypted-ticket"
        private const val EXPIRY_KEY = "expiry"
        private const val VERIFIER_KEY = "pending-verifier"
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val settings = context.getSharedPreferences("native-app-settings-v1", Context.MODE_PRIVATE)
    private val uiLanguage: String get() = NativeUiText.normalize(settings.getString("language", ""))
    private fun label(key: String) = NativeYouTubeAccountStatusStrings.get(uiLanguage, key)
    private var ticket: String? = restore()
    private var expiry: Long = prefs.getLong(EXPIRY_KEY, 0L)
    var authenticated by mutableStateOf(ticket != null && expiry > System.currentTimeMillis())
        private set
    var sessionGeneration by mutableStateOf(0L)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
        private set
    var videoState by mutableStateOf(AccountVideoState())
        private set
    var subscribedChannels by mutableStateOf<List<Pair<String, String>>>(emptyList())
        private set
    var subscriptionsNextPageToken by mutableStateOf("")
        private set
    var subscriptionMessage by mutableStateOf("")
        private set
    var subscriptionsBusy by mutableStateOf(false)
        private set

    private fun aesKey(): SecretKey {
        val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keystore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun b64(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun un64(value: String): ByteArray =
        Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun persist(raw: String, expires: Long) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey())
        val encoded = b64(cipher.iv) + "." + b64(cipher.doFinal(raw.toByteArray(Charsets.UTF_8)))
        prefs.edit().putString(TOKEN_KEY, encoded).putLong(EXPIRY_KEY, expires).apply()
        sessionGeneration++
        ticket = raw
        expiry = expires
        authenticated = true
        videoState = AccountVideoState()
        subscribedChannels = emptyList()
        subscriptionsNextPageToken = ""
        subscriptionMessage = ""
        subscriptionsBusy = false
        busy = false
    }

    private fun restore(): String? {
        return try {
            val expires = prefs.getLong(EXPIRY_KEY, 0L)
            if (expires <= System.currentTimeMillis()) return null
            val parts = prefs.getString(TOKEN_KEY, null)?.split('.') ?: return null
            if (parts.size != 2) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, aesKey(), GCMParameterSpec(128, un64(parts[0])))
            String(cipher.doFinal(un64(parts[1])), Charsets.UTF_8)
        } catch (_: Exception) { null }
    }

    fun startAuthorization(): Uri {
        val random = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val verifier = b64(random)
        val challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        prefs.edit().putString(VERIFIER_KEY, verifier).apply()
        message = label("authorizationOpening")
        return Uri.parse(BASE).buildUpon()
            .appendPath("auth").appendPath("native").appendPath("start")
            .appendQueryParameter("challenge", challenge)
            .build()
    }

    private fun expire() {
        prefs.edit().remove(TOKEN_KEY).remove(EXPIRY_KEY).apply()
        sessionGeneration++
        ticket = null
        expiry = 0
        authenticated = false
        subscriptionsBusy = false
        busy = false
        videoState = AccountVideoState()
        subscribedChannels = emptyList()
        subscriptionsNextPageToken = ""
        subscriptionMessage = ""
    }

    fun signOut() {
        expire()
        message = label("signedOut")
    }

    private fun errorText(error: String): String = when (error) {
        "COMMENTS_DISABLED" -> label("commentsDisabled")
        "SESSION_EXPIRED", "NATIVE_AUTH_INVALID" ->
            label("sessionExpired")
        "QUOTA_EXCEEDED", "RATE_LIMITED" -> label("quota")
        "INSUFFICIENT_PERMISSIONS" -> label("permissions")
        "INELIGIBLE_ACCOUNT" -> label("ineligible")
        "NETWORK" -> label("network")
        else -> label("error")
    }

    private suspend fun api(path: String, method: String = "GET",
                            body: JSONObject? = null, bearer: String? = ticket, publicComments: Boolean = false): JSONObject =
        withContext(Dispatchers.IO) {
            val url = URL(BASE + "/" + path.removePrefix("/"))
            require(url.protocol == "https" && url.host == "youtube-auth.tifloacosta.com")
            val connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 20000
            connection.requestMethod = method
            connection.setRequestProperty("Accept", "application/json")
            if (publicComments) {
                connection.setRequestProperty("Origin", "https://tifloacosta.com")
                connection.useCaches = false
                connection.instanceFollowRedirects = false
            }
            if (!bearer.isNullOrBlank()) connection.setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            try {
                val code = connection.responseCode
                val input = if (code in 200..299) connection.inputStream else connection.errorStream
                val content = input?.use {
                    if (publicComments) NativeReaderFormats.readBounded(it, 512 * 1024).toString(Charsets.UTF_8)
                    else it.readBytes().take(128_000).toByteArray().toString(Charsets.UTF_8)
                }.orEmpty()
                val data = try { JSONObject(content) } catch (_: Exception) { JSONObject() }
                if (code !in 200..299) throw IllegalStateException(data.optString("error", "NETWORK"))
                data
            } finally {
                connection.disconnect()
            }
        }

    suspend fun acceptCallback(uri: Uri) {
        if (uri.scheme != CALLBACK_SCHEME || uri.host != "youtube-auth") return
        val verifier = prefs.getString(VERIFIER_KEY, null)
        prefs.edit().remove(VERIFIER_KEY).apply()
        val rejected = uri.getQueryParameter("error")
        if (rejected != null) {
            message = label("authRejected")
            return
        }
        val ticketFromCallback = uri.getQueryParameter("ticket")
        if (ticketFromCallback.isNullOrBlank() || verifier.isNullOrBlank()) {
            message = label("authInvalid")
            return
        }
        busy = true
        try {
            val exchange = api(
                "auth/native/exchange", "POST",
                JSONObject().put("ticket", ticketFromCallback).put("verifier", verifier),
                bearer = ""
            )
            val token = exchange.optString("token")
            val expires = exchange.optLong("expiresAt", 0)
            check(exchange.optBoolean("authenticated") && token.isNotBlank() &&
                expires > System.currentTimeMillis())
            persist(token, expires)
            message = label("signedIn")
        } catch (e: Exception) {
            message = errorText(e.message.orEmpty())
        } finally { busy = false }
    }

    suspend fun checkSession() {
        if (!authenticated) return
        if (expiry <= System.currentTimeMillis()) { expire(); return }
        val generation = sessionGeneration
        try {
            val data = api("session")
            if (generation == sessionGeneration && !data.optBoolean("authenticated")) expire()
        } catch (_: Exception) { /* A network failure should not discard the user's authorization. */ }
    }

    suspend fun loadSubscriptions(more: Boolean = false) {
        if (!authenticated || subscriptionsBusy ||
            (more && subscriptionsNextPageToken.isBlank())) return
        val generation = sessionGeneration
        subscriptionsBusy = true
        subscriptionMessage = ""
        try {
            val route = "subscriptions" + if (more)
                "?pageToken=" + Uri.encode(subscriptionsNextPageToken) else ""
            val response = api(route)
            if(generation != sessionGeneration || !authenticated)return
            val items = response.optJSONArray("items")
            val fresh = (0 until (items?.length() ?: 0)).mapNotNull { i ->
                val item = items?.optJSONObject(i) ?: return@mapNotNull null
                val id = item.optString("id")
                if (!id.matches(Regex("UC[A-Za-z0-9_-]{22}"))) return@mapNotNull null
                id to item.optString("title").ifBlank { id }
            }
            subscribedChannels = if (more) (subscribedChannels + fresh).distinctBy { it.first }
                else fresh.distinctBy { it.first }
            subscriptionsNextPageToken = response.optString("nextPageToken")
            if (subscribedChannels.isEmpty())
                subscriptionMessage = label("noSubscriptions")
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            if(generation != sessionGeneration)return
            if (error.message == "SESSION_EXPIRED") expire()
            else subscriptionMessage = errorText(error.message.orEmpty())
        } finally {
            if(generation == sessionGeneration)subscriptionsBusy = false
        }
    }

    internal suspend fun accountCollection(kind:String,playlistID:String?,pageToken:String):YouTubeNativeSearchPage {
        check(authenticated)
        require(kind in setOf("playlists","liked","uploads","playlist-items"))
        require(playlistID==null || playlistID.matches(Regex("[A-Za-z0-9_-]{10,150}")))
        val generation=sessionGeneration
        val route="account-collection?kind="+Uri.encode(kind)+
            (playlistID?.let{"&playlistId="+Uri.encode(it)}?:"")+
            (if(pageToken.isNotBlank())"&pageToken="+Uri.encode(pageToken) else "")
        val response=try{api(route)}catch(e:Exception){
            if(e is kotlinx.coroutines.CancellationException)throw e
            if(generation==sessionGeneration && e.message=="SESSION_EXPIRED")expire()
            throw e
        }
        if(generation!=sessionGeneration || !authenticated)throw kotlinx.coroutines.CancellationException("Account changed")
        val items=response.getJSONArray("items")
        val list=(0 until items.length()).mapNotNull{index->
            val row=items.optJSONObject(index)?:return@mapNotNull null
            val playlist=row.optString("kind")=="playlist"
            val id=row.optString(if(playlist)"playlistId" else "id")
            val valid=if(playlist)id.matches(Regex("[A-Za-z0-9_-]{10,150}")) else id.matches(Regex("[A-Za-z0-9_-]{11}"))
            if(!valid || playlist!=(kind=="playlists"))return@mapNotNull null
            CatalogItem(id=id,title=row.optString("title").ifBlank{id},language="es",
                category=if(playlist)"youtube-playlist" else "youtube",
                categories=listOf("youtube"),summary=row.optString("description"),
                url="https://www.youtube.com/"+(if(playlist)"playlist?list=" else "watch?v=")+id,
                newsDate=row.optString("publishedAt"),playlistItemId=row.optString("playlistItemId").takeIf{it.matches(Regex("[A-Za-z0-9_-]{1,250}"))})
        }
        return YouTubeNativeSearchPage(list,response.optString("nextPageToken").takeUnless{it==pageToken}.orEmpty())
    }

    internal suspend fun mutatePlaylist(operation:String,playlistID:String?=null,title:String?=null,
        videoID:String?=null,itemID:String?=null) {
        check(authenticated)
        val generation=sessionGeneration
        val body=JSONObject().put("operation",operation)
        playlistID?.let{body.put("playlistId",it)}
        title?.let{body.put("title",it)}
        videoID?.let{body.put("videoId",it)}
        itemID?.let{body.put("itemId",it)}
        try{
            val response=api("account-playlist","POST",body)
            if(generation!=sessionGeneration || !authenticated)throw kotlinx.coroutines.CancellationException("Account changed")
            check(response.optBoolean("ok"))
        }catch(e:Exception){
            if(e is kotlinx.coroutines.CancellationException)throw e
            if(generation==sessionGeneration && e.message=="SESSION_EXPIRED")expire()
            throw e
        }
    }

    suspend fun loadVideoState(videoId: String) {
        videoState = AccountVideoState()
        if (!authenticated || MediaLogic.youTubeVideoId("https://youtu.be/$videoId") != videoId) return
        val generation = sessionGeneration
        try {
            val state = api("state?videoId=" + Uri.encode(videoId))
            if(generation != sessionGeneration || !authenticated)return
            videoState = AccountVideoState(
                subscribed = if (state.has("subscribed")) state.optBoolean("subscribed") else null,
                rating = state.optString("rating")
            )
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { if(generation == sessionGeneration)message = errorText(e.message.orEmpty()) }
    }

    internal suspend fun commentPage(videoId: String, parentId: String?, pageToken: String): NativeYouTubeCommentPage {
        require(MediaLogic.youTubeVideoId("https://youtu.be/$videoId") == videoId)
        val route = if (parentId == null) "video-comments?videoId=" + Uri.encode(videoId)
            else "comment-replies?parentId=" + Uri.encode(parentId)
        try {
            val data = api(route + "&pageToken=" + Uri.encode(pageToken), bearer = "", publicComments = true)
            val rows = data.getJSONArray("items")
            val items = (0 until rows.length()).map { i ->
                val row = rows.getJSONObject(i)
                NativeYouTubeComment(row.getString("id"), row.optString("author"),
                    row.optString("text"), row.optString("publishedAt"), row.optInt("replyCount"))
            }
            return NativeYouTubeCommentPage(items, data.optString("nextPageToken"))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { throw IllegalStateException(errorText(e.message.orEmpty())) }
    }

    internal suspend fun publishReply(videoId: String, parentId: String, text: String): Boolean {
        if (!authenticated || busy || text.isBlank() || text.length > 10000) return false
        val generation = sessionGeneration
        busy = true
        return try {
            val result = api("comment-reply", "POST", JSONObject().put("videoId", videoId)
                .put("parentId", parentId).put("text", text.trim()))
            if(generation != sessionGeneration || !authenticated)return false
            if (!result.optBoolean("commented")) throw IllegalStateException("YOUTUBE_ERROR")
            message = label("commentPublished")
            true
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) {
            if(generation == sessionGeneration){
                if (e.message == "SESSION_EXPIRED") expire()
                else message = errorText(e.message.orEmpty())
            }
            false
        } finally { if(generation == sessionGeneration)busy = false }
    }

    suspend fun act(action: String, videoId: String, comment: String? = null): Boolean {
        if (!authenticated || busy ||
            action !in setOf("like", "unlike", "subscribe", "unsubscribe", "comment") ||
            MediaLogic.youTubeVideoId("https://youtu.be/$videoId") != videoId) return false
        if (action == "comment" && comment.isNullOrBlank()) {
            message = label("commentEmpty")
            return false
        }
        val generation = sessionGeneration
        busy = true
        return try {
            val body = JSONObject().put("videoId", videoId)
            if (comment != null) body.put("text", comment.trim())
            val result = api(action, "POST", body)
            if(generation != sessionGeneration || !authenticated)return false
            videoState = videoState.copy(
                rating = result.optString("rating").takeIf { it.isNotBlank() } ?: videoState.rating,
                subscribed = if (result.has("subscribed")) result.optBoolean("subscribed")
                    else videoState.subscribed
            )
            message = when (action) {
                "like" -> label("liked")
                "subscribe" -> label("subscribed")
                "unlike" -> youtubeRemovalCopy(uiLanguage,2)
                "unsubscribe" -> youtubeRemovalCopy(uiLanguage,3)
                else -> label("commentPublished")
            }
            true
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) {
            if(generation == sessionGeneration){
                if (e.message == "SESSION_EXPIRED") expire()
                else message = errorText(e.message.orEmpty())
            }
            false
        } finally { if(generation == sessionGeneration)busy = false }
    }
}

package com.tifloacosta.nativeprototype

import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlin.math.roundToInt

/** Compact TifloLector home: Importar, Ajustes, Filtros y Mi biblioteca. */
@Composable
fun NativeTifloLector(
    english: Boolean,
    requestedBookId: String? = null,
    onReaderRequestHandled: () -> Unit = {},
    sharedUris: List<Uri> = emptyList(),
    sharedSerial: Int = 0,
    onSharedUrisConsumed: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val uiLanguage = LocalNativeUiLanguage.current
    val store = remember { NativeReaderStore(context.applicationContext) }
    val organization = remember { NativeReaderOrganization(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var library by remember { mutableStateOf<List<ReaderBook>>(emptyList()) }
    var legacyState by remember { mutableStateOf<LegacyLibraryState?>(null) }
    var legacyBooks by remember { mutableStateOf<List<LegacyLibraryBook>>(emptyList()) }
    var legacyReadError by remember { mutableStateOf("") }
    // La biblioteca nueva es la predeterminada. El historial anterior permanece
    // recuperable solo si el usuario solicita expresamente verlo.
    LaunchedEffect(Unit) {
        try {
            val previous = withContext(Dispatchers.IO) {
                NativeLegacyLibraryCheck.inspect(context.applicationContext)
            }
            legacyState = previous
            if ((previous.bookCount ?: 0) > 0) {
                legacyBooks = withContext(Dispatchers.IO) {
                    NativeLegacyLibraryCheck.listBooks(context.applicationContext)
                }
            }
        } catch (failure: Exception) {
            legacyReadError = NativeReaderLegacyStrings.get(uiLanguage, "earlierError")
        }
    }
    var folderNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var queuedIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var bookmarkBook by remember { mutableStateOf<ReaderBook?>(null) }
    var selectedBook by remember { mutableStateOf<ReaderBook?>(null) }
    var selectedText by remember { mutableStateOf("") }
    var playOnOpen by remember { mutableStateOf(false) }
    var exportBookId by remember { mutableStateOf<String?>(null) }
    var screen by rememberSaveable { mutableStateOf("home") }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var order by rememberSaveable { mutableIntStateOf(0) }
    val preferences = remember { context.getSharedPreferences("native-reader-preferences", 0) }
    val feedbackView = LocalView.current
    var talkBackDetail by rememberSaveable {
        mutableIntStateOf(preferences.getInt("talkback-library-details", 0).coerceIn(0, 2))
    }
    var visibleCount by rememberSaveable { mutableIntStateOf(10) }
    val libraryListState = rememberLazyListState()
    val adjustableBookActions = LocalNativeAdjustableMenus.current
    LaunchedEffect(filter, order) { libraryListState.scrollToItem(0) }
    var error by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<ReaderBook?>(null) }
    var rename by remember { mutableStateOf<ReaderBook?>(null) }
    var proposedTitle by remember { mutableStateOf("") }
    var moveBook by remember { mutableStateOf<ReaderBook?>(null) }
    var proposedFolder by remember { mutableStateOf("") }
    var deleteBook by remember { mutableStateOf<ReaderBook?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedBookIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingDeleteBooks by remember { mutableStateOf<List<ReaderBook>>(emptyList()) }
    var pendingMoveBooks by remember { mutableStateOf<List<ReaderBook>>(emptyList()) }
    var batchConversionIds by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var bulkFolderName by remember { mutableStateOf("") }
    var pendingBulkShare by remember { mutableStateOf<NativeReaderBulkShare.Prepared?>(null) }
    var bulkBusy by remember { mutableStateOf(false) }
    var bulkNotice by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var importStatus by remember { mutableStateOf("") }
    var fileImportJob by remember { mutableStateOf<Job?>(null) }
    var importResult by remember { mutableStateOf("") }
    var sharedImportNotice by remember { mutableStateOf("") }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var rate by remember {
        mutableFloatStateOf(preferences.getFloat("rate", 1f).coerceIn(.6f, 1.8f))
    }

    fun refresh() {
        scope.launch {
            try {
                val current = withContext(Dispatchers.IO) {
                    val books = store.list()
                    Triple(books, organization.folders(books), organization.queue(books))
                }
                library = current.first
                folderNames = current.second
                queuedIds = current.third
                error = ""
            } catch (e: Exception) {
                // Preserve the last visible library rather than showing an
                // empty one if metadata storage temporarily fails.
                error = e.message ?: "No se pudo recuperar la biblioteca. Los archivos no se han borrado."
            } finally { loading = false }
        }
    }
    LaunchedEffect(Unit) {
        try {
            val current = withContext(Dispatchers.IO) {
                val books = store.list()
                Triple(books, organization.folders(books), organization.queue(books))
            }
            library = current.first
            folderNames = current.second
            queuedIds = current.third
        } catch (e: Exception) {
            error = e.message ?: "No se pudo leer la biblioteca. Conserva sus documentos."
        } finally { loading = false }
    }
    LaunchedEffect(requestedBookId) {
        if (!requestedBookId.isNullOrBlank()) {
            try {
                val selection = withContext(Dispatchers.IO) {
                    val match = store.list().firstOrNull { it.id == requestedBookId }
                    if (match != null) {
                        val text = store.read(match)
                        val opened = store.changeBook(match.id) {
                            latest -> latest.copy(lastOpenedAt = System.currentTimeMillis())
                        } ?: match
                        opened to text
                    } else null
                }
                if (selection != null) {
                    selectedText = selection.second
                    selectedBook = selection.first
                    library = library.map { if (it.id == selection.first.id) selection.first else it }
                    playOnOpen = false
                    screen = "home"
                } else error = NativeReaderLegacyStrings.get(uiLanguage, "missingBook")
            } catch (e: Exception) {
                error = e.message ?: "No se pudo recuperar el documento."
            } finally {
                onReaderRequestHandled()
            }
        }
    }
    LaunchedEffect(sharedSerial) {
        if (sharedSerial != 0 && sharedUris.isNotEmpty()) {
            val importedSharedBooks = mutableListOf<ReaderBook>()
            error = ""
            sharedImportNotice = ""
            try {
                sharedUris.forEachIndexed { index, uri ->
                    importStatus = NativeReaderLegacyStrings.get(uiLanguage, "sharedProgress", index + 1, sharedUris.size)
                    try {
                        val importedBook = runInterruptible(Dispatchers.IO) { store.import(uri) }
                        importedSharedBooks.add(importedBook)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error += (e.message ?: NativeReaderLegacyStrings.get(uiLanguage, "sharedFailure")) + "\n"
                    }
                }
                sharedImportNotice = NativeReaderLegacyStrings.get(uiLanguage, "sharedDone", importedSharedBooks.size, sharedUris.size)
                NativeReaderFeedback.confirmImport(feedbackView, preferences, sharedUris.size, importedSharedBooks.size)
                // Opening a single shared document immediately avoids making TalkBack
                // users find the just-imported book again. Multiple documents remain
                // grouped in the library instead of opening an arbitrary last item.
                if (sharedUris.size == 1 && importedSharedBooks.size == 1) {
                    try {
                        val book = importedSharedBooks.single()
                        val (text, opened) = withContext(Dispatchers.IO) {
                            val text = store.read(book)
                            val opened = store.changeBook(book.id) {
                                latest -> latest.copy(lastOpenedAt = System.currentTimeMillis())
                            } ?: book
                            text to opened
                        }
                        selectedText = text
                        selectedBook = opened
                        playOnOpen = false
                        screen = "home"
                    } catch (e: Exception) {
                        error += (e.message ?: "No se pudo abrir el documento importado.") + "\n"
                    }
                }
            } finally {
                importStatus = ""
                refresh()
                onSharedUrisConsumed()
            }
        }
    }

    fun open(book: ReaderBook, startSpeech: Boolean = false, openExport: Boolean = false) {
        exportBookId = if (openExport) book.id else null
        error = ""
        scope.launch {
            try {
                val (text, openedBook) = withContext(Dispatchers.IO) {
                    val text = store.read(book)
                    // Opening a document must count even if playback never starts.
                    val latest = store.changeBook(book.id) {
                        latest -> latest.copy(lastOpenedAt = System.currentTimeMillis())
                    } ?: book
                    text to latest
                }
                selectedText = text
                playOnOpen = startSpeech
                selectedBook = openedBook
                library = library.map { if (it.id == openedBook.id) openedBook else it }
            } catch (e: Exception) { error = e.message ?: "No se pudo abrir el documento." }
        }
    }
    fun save(book: ReaderBook) {
        // Detect which fields the UI actually edited, so a background audio
        // progress update cannot be overwritten by an older Compose snapshot.
        val previous = selectedBook?.takeIf { it.id == book.id }
            ?: library.firstOrNull { it.id == book.id } ?: book
        if (selectedBook?.id == book.id) selectedBook = book
        library = library.map { if (it.id == book.id) book else it }
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    store.changeBook(book.id) { latest ->
                        latest.copy(
                            title = if (book.title != previous.title) book.title else latest.title,
                            favorite = if (book.favorite != previous.favorite) book.favorite
                                else latest.favorite,
                            folder = if (book.folder != previous.folder) book.folder else latest.folder,
                            finished = if (book.finished != previous.finished) book.finished
                                else latest.finished,
                            offset = if (book.offset != previous.offset) book.offset else latest.offset,
                            marks = if (book.marks != previous.marks) book.marks else latest.marks,
                            audioMarks = if (book.audioMarks != previous.audioMarks) book.audioMarks
                                else latest.audioMarks,
                            trackIndex = if (book.trackIndex != previous.trackIndex)
                                book.trackIndex else latest.trackIndex,
                            audioPositionMs = if (book.audioPositionMs != previous.audioPositionMs)
                                book.audioPositionMs else latest.audioPositionMs
                        )
                    }
                }
                if (saved != null) {
                    if (selectedBook?.id == saved.id) selectedBook = saved
                    library = library.map { if (it.id == saved.id) saved else it }
                }
            } catch (e: Exception) {
                error = e.message ?: "No se pudo guardar el cambio."
            }
        }
    }
    val localVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            error = ""
            runCatching { NativeStreamPlaybackService.startLocalVideo(context, videoLabel(uiLanguage,0), uri) }
                .onFailure { error = videoLabel(uiLanguage,3) }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty() && fileImportJob == null) fileImportJob = scope.launch {
            error = ""
            importResult = ""
            var imported = 0
            val failures = mutableListOf<String>()
            try {
                uris.forEachIndexed { index, uri ->
                    importStatus = NativeReaderLegacyStrings.get(uiLanguage, "importProgress", index + 1, uris.size)
                    try {
                        runInterruptible(Dispatchers.IO) {
                            store.import(uri) { page, total ->
                                mainHandler.post {
                                    if (fileImportJob?.isActive != true) return@post
                                    importStatus = when {
                                        total < 0 -> NativeReaderLegacyStrings.get(uiLanguage, "extracting", page)
                                        else -> NativeReaderLegacyStrings.get(uiLanguage, "recognizing", page, total)
                                    }
                                }
                            }
                        }
                        imported++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failures.add(e.message ?: "No se pudo importar.")
                    }
                }
                NativeReaderFeedback.confirmImport(feedbackView, preferences, uris.size, imported)
            } finally {
                fileImportJob = null
                importStatus = ""
                refresh()
                importResult = NativeReaderLegacyStrings.get(uiLanguage, "imported", imported) +
                    (if (failures.isEmpty()) ""
                    else NativeReaderLegacyStrings.get(uiLanguage, "failures", failures.size) + failures.joinToString(" "))
                screen = "home"
            }
        }
    }
    fun back() {
        if (bulkBusy) return
        if (selectedBook != null) { selectedBook = null; selectedText = ""; playOnOpen = false; exportBookId = null; refresh() }
        else if (screen == "catalogs") screen = "import"
        else if (screen == "folders" || screen == "queue") screen = "home"
        else if (screen != "home") screen = "home"
        else if (selectionMode) { selectionMode = false; selectedBookIds = emptySet() }
        else onBack()
    }
    BackHandler { back() }
    bookmarkBook?.let { book ->
        NativeReaderBookmarksPanel(english, book,
            onTextMark = { mark ->
                bookmarkBook = null
                val target = book.copy(offset = mark.coerceIn(0, book.length))
                if (NativeReaderPlaybackService.snapshot.value.bookId == book.id) {
                    NativeReaderPlaybackService.send(context,
                        NativeReaderPlaybackService.ACTION_SEEK, book.id, target.offset)
                } else save(target)
                open(target)
            },
            onAudioMark = { mark ->
                bookmarkBook = null
                NativeReaderPlaybackService.start(context, book.id, audio = true,
                    segmentIndex = mark.segmentIndex, positionMs = mark.positionMs)
                open(book)
            },
            onBack = { bookmarkBook = null })
        return
    }
    selectedBook?.let { book ->
        NativeReadingScreen(
            book = book,
            fullText = selectedText,
            english = english,
            startOnOpen = playOnOpen,
            openExportOnStart = exportBookId == book.id,
            rate = rate,
            onRateChange = { rate = it; preferences.edit().putFloat("rate", it).apply() },
            onUpdate = ::save,
            onBookmarkSaved = { saved ->
                // The bookmark writer already committed the index; do not save a stale copy.
                if (selectedBook?.id == saved.id) selectedBook = saved
                library = library.map { if (it.id == saved.id) saved else it }
            },
            onOcrCompleted = {
                scope.launch {
                    val fresh = withContext(Dispatchers.IO) {
                        val updated = store.list().firstOrNull { it.id == book.id }
                        if (updated != null) updated to store.read(updated) else null
                    }
                    if (fresh != null) {
                        selectedBook = fresh.first
                        selectedText = fresh.second
                        library = library.map { if (it.id == fresh.first.id) fresh.first else it }
                    }
                }
            },
            onDeleteRequest = { deleteBook = book; selectedBook = null; selectedText = "" },
            onBack = { selectedBook = null; selectedText = ""; playOnOpen = false; refresh() }
        )
        return
    }
    if (screen == "folders") {
        NativeReaderFolderManager(english, library, folderNames, organization, store,
            onChanged = { refresh() },
            onBack = { screen = "home"; refresh() })
        return
    }
    if (screen == "queue") {
        NativeReaderQueueManager(english, library, queuedIds, organization,
            onChanged = { refresh() },
            onOpen = { open(it) },
            onBack = { screen = "home"; refresh() })
        return
    }
    if (screen == "batchConversion") {
        NativeReaderBatchExportScreen(store, batchConversionIds, uiLanguage) {
            batchConversionIds = arrayListOf()
            screen = "home"
        }
        return
    }
    if (screen == "settings") {
        NativeReaderGeneralSettings(english, onDataRestored = { refresh() }) {
            screen = "home"
            refresh()
        }
        return
    }
    if (screen == "filters") {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { screen = "home" }) {
                Text(NativeReaderLegacyStrings.get(uiLanguage, "backReader"))
            }
            Text(NativeReaderLibraryStrings.get(uiLanguage, "filters"),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() })
            ReaderAdjustableChoice(
                NativeReaderLibraryStrings.get(uiLanguage, "details"),
                NativeReaderLibraryStrings.detailLevels(uiLanguage), talkBackDetail
            ) {
                talkBackDetail = it
                preferences.edit().putInt("talkback-library-details", it).apply()
            }
            ReaderAdjustableChoice(
                NativeReaderLibraryStrings.get(uiLanguage, "filter"),
                NativeReaderBookFilters.formatFilters(uiLanguage), filter
            ) { filter = it; visibleCount = 10 }
            ReaderAdjustableChoice(
                NativeReaderLibraryStrings.get(uiLanguage, "sort"),
                NativeReaderBookFilters.sortChoices(uiLanguage), order
            ) { order = it }
            TextButton(onClick = { screen = "queue" }, modifier = Modifier.fillMaxWidth()) {
                Text(NativeReaderLibraryStrings.get(uiLanguage, "queue"))
            }
        }
        return
    }
    if (screen == "catalogs") {
        NativeReaderCatalogsScreen(english,
            onImport = { entry ->
                scope.launch {
                    error = ""
                    try {
                        val book = withContext(Dispatchers.IO) {
                            val (ext, bytes) = NativeReaderOPDS.download(entry)
                            store.importBytes(entry.title.take(120) + "." + ext, ext, bytes)
                        }
                        refresh()
                        screen = "home"
                        open(book)
                    } catch (e: Exception) { error = e.message.orEmpty() }
                }
            },
            onBack = { screen = "import" }
        )
        return
    }
    if (screen == "import") {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { screen = "home" }) {
                Text(NativeReaderLegacyStrings.get(uiLanguage, "backReader"))
            }
            Text(NativeReaderLibraryStrings.get(uiLanguage, "import"),
                style = MaterialTheme.typography.headlineSmall)
            Button(onClick = { importer.launch(arrayOf("*/*")) },
                enabled = importStatus.isBlank(),
                modifier = Modifier.fillMaxWidth()) {
                Text(NativeReaderLegacyStrings.get(uiLanguage, "files"))
            }
            Button(onClick = { localVideoPicker.launch(arrayOf("video/*")) },
                enabled = importStatus.isBlank(), modifier = Modifier.fillMaxWidth()) {
                Text(videoLabel(uiLanguage,0))
            }
            val localStream by NativeStreamPlaybackService.state.collectAsState()
            if (localStream.cinema && localStream.url.startsWith("local-video:")) {
                NativeCinemaVideoSurface(localStream)
                NativeStreamTransport()
                if (localStream.failed) Text(videoLabel(uiLanguage,3),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            Button(onClick = { screen = "catalogs" }, modifier = Modifier.fillMaxWidth()) {
                Text(NativeReaderLegacyStrings.get(uiLanguage, "opds"))
            }
            Text(NativeReaderLegacyStrings.get(uiLanguage, "storageHint"))
            if (importStatus.isNotBlank()) Text(importStatus)
            if (fileImportJob != null) {
                TextButton(onClick = { fileImportJob?.cancel() }) {
                    Text(NativeMusicText.get(uiLanguage, "cancel"))
                }
            }
            if (error.isNotBlank()) Text(error)
        }
        return
    }

    val folders = folderNames
    val shown = NativeReaderBookFilters.apply(library, filter, order, folder = "",
        queueIds = queuedIds)
    val visibleSelection = NativeReaderBulkSelection.visible(shown.take(visibleCount), selectedBookIds)

    fun finishBulk(count: Int, label: String = readerBulkText(uiLanguage, 7)) {
        selectedBookIds = emptySet()
        selectionMode = false
        bulkNotice = "$label: $count"
        refresh()
    }

    fun bulkFailure(failure: Exception) {
        bulkNotice = readerBulkText(uiLanguage, 11) + ": " + failure.message.orEmpty()
        refresh()
    }

    fun favoriteSelection(favorite: Boolean) {
        val targetIDs = visibleSelection.map { it.id }.toSet()
        if (bulkBusy || targetIDs.isEmpty()) return
        bulkBusy = true
        bulkNotice = ""
        scope.launch {
            try {
                val count = withContext(Dispatchers.IO) {
                    store.changeSelectedBooks(targetIDs) { it.copy(favorite = favorite) }
                }
                finishBulk(count)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { bulkFailure(e) }
            finally { bulkBusy = false }
        }
    }

    fun moveSelection(folder: String, create: Boolean) {
        val targetIDs = pendingMoveBooks.map { it.id }.toSet()
        if (bulkBusy || targetIDs.isEmpty()) return
        pendingMoveBooks = emptyList()
        bulkBusy = true
        bulkNotice = ""
        scope.launch {
            try {
                val count = withContext(Dispatchers.IO) {
                    organization.moveSelectedBooks(targetIDs, folder, create, store)
                }
                finishBulk(count)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { bulkFailure(e) }
            finally { bulkBusy = false }
        }
    }

    fun shareSelection() {
        val targetIDs = visibleSelection.map { it.id }.toSet()
        if (bulkBusy || targetIDs.isEmpty()) return
        if (targetIDs.size > 200) { bulkNotice = readerBulkText(uiLanguage, 12); return }
        bulkBusy = true
        bulkNotice = ""
        scope.launch {
            try {
                val prepared = withContext(Dispatchers.IO) {
                    NativeReaderBulkShare.prepare(context, store, targetIDs)
                }
                if (prepared.fallbackCount > 0) pendingBulkShare = prepared
                else NativeReaderBulkShare.present(context, prepared, readerBulkText(uiLanguage, 0))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { bulkFailure(e) }
            finally { bulkBusy = false }
        }
    }

    val actions = NativeReaderLegacyStrings.actions(uiLanguage)

    /**
     * Continue with the existing TifloLector for an older book. No copying,
     * deletion or position conversion: the original reader retains all marks.
     */
    fun openPreviousBook(bookId: String? = null) {
        val navigation = context.getSharedPreferences(
            "tiflo-reader-navigation", android.content.Context.MODE_PRIVATE
        )
        val change = navigation.edit().putBoolean("open-existing-library", true)
        if (bookId.isNullOrBlank()) change.remove("open-existing-book-id")
        else change.putString("open-existing-book-id", bookId)
        if (!change.commit()) {
            error = NativeReaderLegacyStrings.get(uiLanguage, "previousOpenError")
            return
        }
        try {
            val backIntent = Intent().setClassName(
                context.packageName, "com.tifloacosta.app.MainActivity"
            ).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            context.startActivity(backIntent)
            (context as? android.app.Activity)?.finish()
        } catch (failure: Exception) {
            navigation.edit().remove("open-existing-library")
                .remove("open-existing-book-id").apply()
            error = NativeReaderLegacyStrings.get(uiLanguage, "previousUnavailable")
        }
    }

    if (screen == "legacy") {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = { screen = "home" }) {
                Text(NativeReaderLegacyStrings.get(uiLanguage, "backReader"))
            }
            Text(NativeReaderLegacyStrings.get(uiLanguage, "legacyRecover"),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() })
            legacyState?.let { state ->
                if (legacyReadError.isNotBlank()) Text(legacyReadError)
                if (state.databasePresent && state.bookCount == null) {
                    Text(NativeReaderLegacyStrings.get(uiLanguage, "legacyUnreadable"))
                } else if ((state.bookCount ?: 0) > 0) {
                    Text(NativeReaderLegacyStrings.get(uiLanguage, "legacyCount", state.bookCount ?: 0))
                    legacyBooks.forEach { previous ->
                        TextButton(onClick = { openPreviousBook(previous.id) },
                            modifier = Modifier.fillMaxWidth()) {
                            Text(NativeReaderLegacyStrings.get(uiLanguage, "legacyOpen") + previous.title)
                        }
                    }
                    if (legacyBooks.size < (state.bookCount ?: 0)) {
                        TextButton(onClick = {
                            scope.launch {
                                try {
                                    val next = withContext(Dispatchers.IO) {
                                        NativeLegacyLibraryCheck.listBooks(context.applicationContext,
                                            offset = legacyBooks.size, limit = 20)
                                    }
                                    legacyBooks = legacyBooks + next
                                } catch (_: Exception) {
                                    legacyReadError = NativeReaderLegacyStrings.get(uiLanguage, "legacyLoadError")
                                }
                            }
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text(NativeReaderLegacyStrings.get(uiLanguage, "legacyMore"))
                        }
                    }
                }
                if (state.databasePresent && state.bookCount != 0) {
                    TextButton(onClick = { openPreviousBook() }, modifier = Modifier.fillMaxWidth()) {
                        Text(NativeReaderLegacyStrings.get(uiLanguage, "legacyComplete"))
                    }
                }
            }
        }
        return
    }

    val conversion by NativeReaderConversionOwner.state.collectAsState()
    LaunchedEffect(Unit){NativeReaderConversionOwner.initialize(context.applicationContext,uiLanguage)}
    LaunchedEffect(conversion.result?.id){if(conversion.result!=null)refresh()}
    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), state = libraryListState,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "library-header") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = ::back, enabled = !bulkBusy) { Text(NativeReaderLibraryStrings.get(uiLanguage, if (selectionMode) "done" else "home")) }
        if (sharedImportNotice.isNotBlank()) Text(sharedImportNotice,
            modifier = NativeReaderFeedback.announcementModifier(preferences))
        NativeReaderConversionSummary(uiLanguage,conversion)
        Text("TifloLector", style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() })
        if (!selectionMode) Button(onClick = { screen = "import" }, modifier = Modifier.fillMaxWidth()) {
            Text(NativeReaderLibraryStrings.get(uiLanguage, "import"))
        }
        // The library must be immediately reachable after Import with TalkBack.
        Text(NativeReaderLibraryStrings.get(uiLanguage, "myLibrary"),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() })
        if (!selectionMode) TextButton(onClick = {
            selectedBookIds = emptySet()
            bulkNotice = ""
            selectionMode = true
        }) { Text(NativeReaderLibraryStrings.get(uiLanguage, "select")) }
        if (bulkNotice.isNotBlank()) Text(bulkNotice,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if (selectionMode) {
            val canOperate = visibleSelection.isNotEmpty() && !bulkBusy
            Text(NativeReaderLibraryStrings.get(uiLanguage, "selectedCount") + ": " + visibleSelection.size,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (bulkBusy) Text(readerBulkText(uiLanguage, 8),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            TextButton(onClick = { selectedBookIds = selectedBookIds + shown.take(visibleCount).map { it.id } },
                enabled = shown.isNotEmpty() && !bulkBusy) { Text(nativeReaderExtraText(uiLanguage, 1)) }
            TextButton(onClick = { selectedBookIds = emptySet() }, enabled = selectedBookIds.isNotEmpty() && !bulkBusy) {
                Text(nativeReaderExtraText(uiLanguage, 2))
            }
            TextButton(onClick = ::shareSelection, enabled = canOperate) {
                Text(readerBulkText(uiLanguage, 0))
            }
            if (visibleSelection.isNotEmpty() && visibleSelection.all { it.length > 0 }) {
                TextButton(onClick = {
                    batchConversionIds = ArrayList(visibleSelection.map { it.id })
                    screen = "batchConversion"
                }, enabled = canOperate && visibleSelection.size <= NativeReaderBatchDocumentExport.MAX_DOCUMENTS) {
                    Text(readerBatchExportText(uiLanguage, 0))
                }
                if (visibleSelection.size > NativeReaderBatchDocumentExport.MAX_DOCUMENTS)
                    Text(readerBatchExportText(uiLanguage, 7))
            }
            TextButton(onClick = {
                pendingMoveBooks = visibleSelection
                bulkFolderName = ""
            }, enabled = canOperate) { Text(readerBulkText(uiLanguage, 1)) }
            TextButton(onClick = { favoriteSelection(true) }, enabled = canOperate) {
                Text(readerBulkText(uiLanguage, 2))
            }
            TextButton(onClick = { favoriteSelection(false) }, enabled = canOperate) {
                Text(readerBulkText(uiLanguage, 3))
            }
            Button(onClick = { pendingDeleteBooks = visibleSelection }, enabled = canOperate) {
                Text(readerBulkText(uiLanguage, 4))
            }
        }
        if (loading) Text(NativeReaderLibraryStrings.get(uiLanguage, "loading"))
        else if (shown.isEmpty()) Text(
            NativeReaderLibraryStrings.get(uiLanguage, "empty")
        )
        }
        }
        items(shown.take(visibleCount), key = { it.id }) { book ->
            var action by remember(book.id) { mutableIntStateOf(0) }
            fun run(which: Int) {
                when (which) {
                    0 -> open(book)
                    2 -> bookmarkBook = book
                    1 -> open(book, startSpeech = true)
                    3 -> save(book.copy(favorite = !book.favorite))
                    4 -> info = book
                    5 -> { proposedTitle = book.title; rename = book }
                    6 -> { proposedFolder = book.folder; moveBook = book }
                    7 -> deleteBook = book
                    8 -> scope.launch {
                        withContext(Dispatchers.IO) {
                            if (book.id in queuedIds)
                                organization.removeFromQueue(book.id, store.list())
                            else organization.enqueue(book.id, store.list())
                        }
                        refresh()
                    }
                    9 -> save(book.copy(finished = !book.finished))
                    10 -> open(book, openExport = true)
                }
            }
            // One TalkBack stop per book: title, selected action, then progress.
            // Clear the Material button/text semantics before assigning the final
            // accessible name. Otherwise the title can be announced twice.
            val readingStatus = when {
                book.finished -> NativeReaderLibraryStrings.get(uiLanguage, "finished")
                book.tracks.isNotEmpty() ->
                    NativeReaderLibraryStrings.get(uiLanguage, "audioSection") + " " +
                    (book.trackIndex + 1) + " / " +
                    book.audioSegments.ifEmpty { book.tracks.map { ReaderAudioSegment(0) } }.size
                else -> NativeReaderLibraryStrings.get(uiLanguage, "read") + " " +
                    ReaderUnits.percent(book.offset, book.length) +
                    " " + NativeReaderLibraryStrings.get(uiLanguage, "percent")
            }
            if (selectionMode) {
                OutlinedButton(enabled = !bulkBusy, onClick = {
                    selectedBookIds = if (book.id in selectedBookIds) selectedBookIds - book.id
                        else selectedBookIds + book.id
                }, modifier = Modifier.fillMaxWidth().semantics {
                    stateDescription = NativeReaderLibraryStrings.get(uiLanguage,
                        if (book.id in selectedBookIds) "selected" else "notSelected")
                }) {
                    Text(book.title)
                }
            } else if (adjustableBookActions) {
            OutlinedButton(onClick = { run(action) },
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics {
                    // One TalkBack stop: title followed by reading progress.
                    // Only the currently selected gesture action appears as state.
                    contentDescription = NativeReaderRowPresentation.label(book, readingStatus, talkBackDetail, uiLanguage)
                    stateDescription = actions[action]
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        action.toFloat(), 0f..actions.lastIndex.toFloat(), actions.size - 2
                    )
                    setProgress { v ->
                        val before = action
                        action = NativeReaderGestureSteps.next(action, v, actions.lastIndex)
                        action != before
                    }
                    onClick(label = NativeReaderLibraryStrings.get(uiLanguage, "bookAction")) {
                        run(action)
                        true
                    }
                    customActions = actions.mapIndexed { i, label ->
                        CustomAccessibilityAction(label) { run(i); true }
                    }
                }) { Text(book.title + ". " + readingStatus) }
            } else {
                NativeReaderBookMenuRow(book.title, book.title + ". " + readingStatus,
                    NativeReaderRowPresentation.label(book, readingStatus, talkBackDetail, uiLanguage),
                    actions, uiLanguage, ::run)
            }
        }
        if (shown.size > visibleCount) item(key = "library-more") {
            TextButton(onClick = { visibleCount += 10 }, enabled = !bulkBusy) {
                Text(NativeReaderLibraryStrings.get(uiLanguage, "more"))
            }
        }
        if (!selectionMode) {
        item(key = "library-options") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { screen = "settings" }, modifier = Modifier.fillMaxWidth()) {
            Text(NativeReaderLibraryStrings.get(uiLanguage, "settings"))
        }
        // Folders are an everyday library operation, not a hidden filter.
        TextButton(onClick = { screen = "folders" }, modifier = Modifier.fillMaxWidth()) {
            Text(NativeReaderLibraryStrings.get(uiLanguage, "folders"))
        }
        TextButton(onClick = { screen = "filters" }, modifier = Modifier.fillMaxWidth()) {
            Text(NativeReaderLibraryStrings.get(uiLanguage, "filters"))
        }
        // La biblioteca de la versión antigua NO forma parte de la biblioteca
        // predeterminada. Los archivos originales no se borran ni se modifican.
        if (legacyState?.databasePresent == true && legacyState?.bookCount != 0) {
            TextButton(onClick = { screen = "legacy" }, modifier = Modifier.fillMaxWidth()) {
                Text(NativeReaderLegacyStrings.get(uiLanguage, "legacyRecover"))
            }
        }
        }
        }
        }
        item(key = "library-status") {
        if (importResult.isNotBlank()) Text(importResult,
            modifier = NativeReaderFeedback.announcementModifier(preferences))
        if (error.isNotBlank()) Text(error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }

    info?.let { book ->
        AlertDialog(onDismissRequest = { info = null },
            title = { Text(NativeReaderBookDialogStrings.get(uiLanguage, "info")) },
            text = { Text(book.title + "\n" + book.format.uppercase() +
                "\n" + NativeReaderBookDialogStrings.get(uiLanguage, "marks") +
                (if (book.tracks.isNotEmpty()) book.audioMarks.size else book.marks.size) +
                "\n" + when {
                    book.finished -> NativeReaderBookDialogStrings.get(uiLanguage, "finished")
                    book.tracks.isNotEmpty() -> NativeReaderBookDialogStrings.get(uiLanguage, "audioSection") +
                        (book.trackIndex + 1) + " / " +
                        (if (book.audioSegments.isNotEmpty()) book.audioSegments.size else book.tracks.size) +
                        ", " + (book.audioPositionMs / 1000) + " s"
                    else -> NativeReaderBookDialogStrings.get(uiLanguage, "read") +
                        ReaderUnits.percent(book.offset, book.length) + "%"
                } + "\n" + NativeReaderBookDialogStrings.get(uiLanguage, "lastRead") +
                if (book.lastReadAt > 0L)
                    java.text.DateFormat.getDateTimeInstance().format(java.util.Date(book.lastReadAt))
                else NativeReaderBookDialogStrings.get(uiLanguage, "never")) },
            confirmButton = { TextButton(onClick = { info = null }) { Text(NativeReaderBookDialogStrings.get(uiLanguage, "ok")) } })
    }
    rename?.let { book ->
        AlertDialog(onDismissRequest = { rename = null },
            title = { Text(NativeReaderBookDialogStrings.get(uiLanguage, "rename")) },
            text = { TextField(value = proposedTitle, onValueChange = { proposedTitle = it.take(180) }) },
            confirmButton = { TextButton(onClick = {
                if (proposedTitle.isNotBlank()) save(book.copy(title = proposedTitle.trim()))
                rename = null
            }) { Text(NativeReaderBookDialogStrings.get(uiLanguage, "save")) } },
            dismissButton = { TextButton(onClick = { rename = null }) { Text(NativeReaderBookDialogStrings.get(uiLanguage, "cancel")) } })
    }
    moveBook?.let { book ->
        AlertDialog(onDismissRequest = { moveBook = null },
            title = { Text(NativeReaderLegacyStrings.get(uiLanguage, "move")) },
            text = { Column {
                TextField(value = proposedFolder, onValueChange = { proposedFolder = it.take(70) },
                    label = { Text(NativeReaderBookDialogStrings.get(uiLanguage, "folder")) })
                if (error.isNotBlank()) Text(error)
                folders.forEach { folder ->
                    TextButton(onClick = { proposedFolder = folder }) { Text(folder) }
                }
                TextButton(enabled = proposedFolder.isNotBlank(), onClick = {
                    val proposed = proposedFolder
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                val name = organization.createFolder(proposed, store.list())
                                store.changeBook(book.id) { it.copy(folder = name) }
                            }
                            moveBook = null
                            refresh()
                        } catch (e: Exception) {
                            error = e.message ?: "No se pudo crear la carpeta."
                        }
                    }
                }) {
                    Text(NativeReaderBookDialogStrings.get(uiLanguage, "createFolder"))
                }
            } },
            confirmButton = { TextButton(onClick = {
                val requested = proposedFolder.trim()
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val candidate = if (requested.isBlank()) ""
                                else organization.folders(store.list())
                                    .firstOrNull { it.equals(requested, ignoreCase = true) }
                                    ?: throw java.io.IOException(
                                        "Esa carpeta no existe. Usa Crear carpeta nueva y mover este libro.")
                            store.changeBook(book.id) { it.copy(folder = candidate) }
                        }
                        moveBook = null
                        refresh()
                    } catch (e: Exception) { error = e.message.orEmpty() }
                }
            }) { Text(NativeReaderBookDialogStrings.get(uiLanguage, "move")) } },
            dismissButton = { TextButton(onClick = { moveBook = null }) { Text(NativeReaderBookDialogStrings.get(uiLanguage, "cancel")) } })
    }
    if (pendingMoveBooks.isNotEmpty()) {
        AlertDialog(onDismissRequest = { pendingMoveBooks = emptyList() },
            title = { Text(readerBulkText(uiLanguage, 1) + ": " + pendingMoveBooks.size) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    TextButton(onClick = { moveSelection("", false) }) { Text(readerBulkText(uiLanguage, 5)) }
                    folders.forEach { folder ->
                        TextButton(onClick = { moveSelection(folder, false) }) { Text(folder) }
                    }
                    TextField(value = bulkFolderName, onValueChange = { bulkFolderName = it.take(70) },
                        label = { Text(NativeReaderBookDialogStrings.get(uiLanguage, "folder")) })
                    TextButton(onClick = { moveSelection(bulkFolderName, true) },
                        enabled = bulkFolderName.isNotBlank()) { Text(readerBulkText(uiLanguage, 6)) }
                }
            },
            confirmButton = { TextButton(onClick = { pendingMoveBooks = emptyList() }) {
                Text(NativeReaderBookDialogStrings.get(uiLanguage, "cancel"))
            } })
    }
    pendingBulkShare?.let { prepared ->
        AlertDialog(onDismissRequest = { pendingBulkShare = null },
            title = { Text(readerBulkText(uiLanguage, 0)) },
            text = { Text(readerBulkText(uiLanguage, 9) + " (" + prepared.fallbackCount + ")") },
            confirmButton = { TextButton(onClick = {
                pendingBulkShare = null
                try { NativeReaderBulkShare.present(context, prepared, readerBulkText(uiLanguage, 0)) }
                catch (e: Exception) { bulkFailure(e) }
            }) { Text(readerBulkText(uiLanguage, 10)) } },
            dismissButton = { TextButton(onClick = { pendingBulkShare = null }) {
                Text(NativeReaderBookDialogStrings.get(uiLanguage, "cancel"))
            } })
    }
    if (pendingDeleteBooks.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingDeleteBooks = emptyList() },
            title = { Text(NativeReaderBookDialogStrings.get(uiLanguage, "deleteMultiple")) },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    Text(NativeReaderBookDialogStrings.get(uiLanguage, "deleteMultipleBody", pendingDeleteBooks.size))
                    pendingDeleteBooks.forEach { book -> Text(book.title) }
                }
            },
            confirmButton = { TextButton(onClick = {
                val targetIDs = pendingDeleteBooks.map { it.id }.toSet()
                pendingDeleteBooks = emptyList()
                if (!bulkBusy) {
                    bulkBusy = true
                    bulkNotice = ""
                    scope.launch {
                        try {
                            val remaining = withContext(Dispatchers.IO) {
                                for (book in store.list().filter { it.id in targetIDs }) {
                                    try {
                                        if (NativeReaderPlaybackService.snapshot.value.bookId == book.id)
                                            NativeReaderPlaybackService.send(context, NativeReaderPlaybackService.ACTION_STOP)
                                        store.delete(book)
                                    } catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { /* Check all remaining IDs below. */ }
                                }
                                val latest = store.list()
                                organization.pruneQueue(latest)
                                latest.filter { it.id in targetIDs }.map { it.id }.toSet()
                            }
                            if (remaining.isEmpty()) finishBulk(targetIDs.size, readerBulkText(uiLanguage, 13))
                            else {
                                selectedBookIds = remaining
                                bulkNotice = readerBulkText(uiLanguage, 13) + ": " + (targetIDs.size - remaining.size) +
                                    ". " + NativeReaderBookDialogStrings.get(uiLanguage, "failedDelete", remaining.size)
                                refresh()
                            }
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { bulkFailure(e) }
                        finally { bulkBusy = false }
                    }
                }
            }) { Text(NativeReaderBookDialogStrings.get(uiLanguage, "delete")) } },
            dismissButton = { TextButton(onClick = { pendingDeleteBooks = emptyList() }) {
                Text(NativeReaderBookDialogStrings.get(uiLanguage, "cancel"))
            } }
        )
    }
    deleteBook?.let { book ->
        AlertDialog(onDismissRequest = { deleteBook = null },
            title = { Text(NativeReaderBookDialogStrings.get(uiLanguage, "deleteSingle")) },
            text = { Text(book.title) },
            confirmButton = { TextButton(onClick = {
                if (NativeReaderPlaybackService.snapshot.value.bookId == book.id) {
                    NativeReaderPlaybackService.send(context, NativeReaderPlaybackService.ACTION_STOP)
                }
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            store.delete(book)
                            organization.pruneQueue(store.list())
                        }
                        if (selectedBook?.id == book.id) {
                            selectedBook = null
                            selectedText = ""
                        }
                        refresh()
                    } catch (e: Exception) {
                        error = e.message ?: "No se pudo eliminar la obra."
                    }
                }
                deleteBook = null
            }) { Text(NativeReaderBookDialogStrings.get(uiLanguage, "delete")) } },
            dismissButton = { TextButton(onClick = { deleteBook = null }) { Text(NativeReaderBookDialogStrings.get(uiLanguage, "cancel")) } })
    }
}

@Composable
private fun NativeReadingScreen(
    book: ReaderBook,
    fullText: String,
    english: Boolean,
    startOnOpen: Boolean,
    openExportOnStart: Boolean,
    rate: Float,
    onRateChange: (Float) -> Unit,
    onUpdate: (ReaderBook) -> Unit,
    onBookmarkSaved: (ReaderBook) -> Unit,
    onOcrCompleted: () -> Unit,
    onDeleteRequest: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val uiLanguage = LocalNativeUiLanguage.current
    if (book.tracks.isNotEmpty()) {
        val store = remember { NativeReaderStore(context.applicationContext) }
        NativeReaderAudioScreen(book, store, english, startOnOpen, onUpdate,
            onDeleteRequest, onBack)
        return
    }
    val speaker = remember(book.id) { NativeReaderSpeaker(context.applicationContext) }
    DisposableEffect(speaker) { onDispose { speaker.close() } }
    val playback by NativeReaderPlaybackService.snapshot.collectAsState()
    val active = playback.bookId == book.id && playback.kind == "text"
    val playing = active && playback.playing
    var offset by remember(book.id) { mutableIntStateOf(book.offset) }
    // Do not replace the accessible text excerpt at each TTS utterance.
    var previewOffset by remember(book.id) { mutableIntStateOf(book.offset) }
    val titleFocusRequester = remember(book.id) { FocusRequester() }
    val playbackFocusRequester = remember(book.id) { FocusRequester() }
    val manualTextFocusRequester = remember(book.id) { FocusRequester() }
    var openingFocusApplied by rememberSaveable(book.id) { mutableStateOf(false) }
    val documentPreferences = remember {
        context.getSharedPreferences("native-reader-preferences", 0)
    }
    val presentationMode = remember(book.id) {
        NativeReaderPresentation.fromStored(documentPreferences.getInt(NativeReaderPresentation.PREFERENCE, 0))
    }
    val brailleFocusText = remember(book.id) {
        documentPreferences.getBoolean(NativeReaderPresentation.BRAILLE_FOCUS, true)
    }
    val manualPresentation = presentationMode != NativeReaderPresentation.VOICE
    val unitPreferenceKey = if (presentationMode == NativeReaderPresentation.BRAILLE)
        NativeReaderPresentation.BRAILLE_UNIT else "unit." + book.id
    var unitType by rememberSaveable(book.id, presentationMode.id) {
        mutableIntStateOf(documentPreferences.getInt(unitPreferenceKey,
            documentPreferences.getInt("unit", 1)).coerceIn(0, 9))
    }
    var showAudio by rememberSaveable(book.id) { mutableStateOf(false) }
    var showPronunciation by rememberSaveable(book.id) { mutableStateOf(false) }
    var profileEditVoice by rememberSaveable(book.id) { mutableStateOf<String?>(null) }
    var showTools by rememberSaveable(book.id) { mutableStateOf(openExportOnStart) }
    val dictionary = remember { NativePronunciationStore(context.applicationContext) }
    var sleepIndex by remember(book.id) { mutableIntStateOf(0) }
    val sleepMinutes = listOf(0, 5, 10, 15, 30, 45, 60)
    val sleepChoices = NativeReaderPlaybackStrings.sleepChoices(uiLanguage)
    var showVisual by rememberSaveable(book.id) { mutableStateOf(false) }
    var selectedAction by rememberSaveable(book.id) { mutableIntStateOf(0) }
    val prefs = remember { context.getSharedPreferences("native-reader-preferences", 0) }
    var textSize by rememberSaveable(book.id) {
        mutableIntStateOf(prefs.getInt("font." + book.id, prefs.getInt("font", 3)).coerceIn(0, 13))
    }
    var lineSpacing by rememberSaveable(book.id) {
        mutableIntStateOf(prefs.getInt("spacing." + book.id, prefs.getInt("spacing", 0)).coerceIn(0, 2))
    }
    var boldText by rememberSaveable(book.id) {
        mutableIntStateOf(prefs.getInt("bold." + book.id, prefs.getInt("bold", 0)).coerceIn(0, 1))
    }
    var voiceName by rememberSaveable(book.id) {
        mutableStateOf(prefs.getString("voice." + book.id, prefs.getString("voice", "")).orEmpty())
    }
    var perBookRate by rememberSaveable(book.id) {
        mutableFloatStateOf(prefs.getFloat("speed." + book.id, rate))
    }
    var followsVoiceSpeed by remember(book.id) { mutableStateOf(!prefs.contains("speed." + book.id)) }

    val phononReady = remember(book.id) {
        NativePhononReader.isAvailable(context.applicationContext)
    }
    val phononVoices = remember(book.id, phononReady) {
        if (phononReady) NativePhononModelStore.voices(context) else emptyList()
    }
    var phononVoice by rememberSaveable(book.id) {
        mutableStateOf(prefs.getString("phonon.voice", "").orEmpty())
    }
    val neuralBookId=remember(book.id){runCatching{java.util.UUID.fromString(book.id)}.getOrNull()}
    var neuralActive by remember(book.id){mutableStateOf(neuralBookId!=null&&neuralReadingRequested(context,neuralBookId))}
    var readingEngine by rememberSaveable(book.id) {
        mutableIntStateOf(prefs.getInt("engine." + book.id, 0))
    }
    LaunchedEffect(book.id, voiceName, neuralActive, readingEngine, speaker.ready.value) {
        followsVoiceSpeed = !prefs.contains("speed." + book.id)
        if (followsVoiceSpeed) {
            val profile = if (!neuralActive && readingEngine == 0) NativeReaderVoiceProfiles.read(
                prefs.all, speaker.engineId(), speaker.profileVoiceName(voiceName).orEmpty()) else null
            perBookRate = NativeReaderVoiceProfiles.rate(profile, null, prefs.getFloat("rate", rate))
        }
    }
    var engineMessage by remember(book.id) { mutableStateOf("") }
    var bookmarkMessage by remember(book.id) { mutableStateOf("") }
    var bookmarkPending by remember(book.id) { mutableStateOf(false) }
    val feedbackView = LocalView.current
    val store = remember { NativeReaderStore(context.applicationContext) }
    val bookmarkScope = rememberCoroutineScope()
    fun reportBookmark(outcome: NativeReaderFeedback.Outcome) {
        bookmarkMessage = NativeReaderFeedback.bookmarkText(uiLanguage, outcome)
        NativeReaderFeedback.confirmBookmark(feedbackView, prefs, outcome)
    }
    LaunchedEffect(book.id, uiLanguage, feedbackView) {
        NativeReaderPlaybackService.bookmarkConfirmations.collect { confirmation ->
            if (confirmation.bookId == book.id && confirmation.kind == "text") {
                reportBookmark(confirmation.outcome)
            }
        }
    }
    var navigationNotice by remember(book.id) { mutableStateOf("") }
    var geminiVoiceIndex by rememberSaveable(book.id) {
        mutableIntStateOf(
            NativeGeminiSpeech.voices.indexOf(prefs.getString("gemini.voice", "Kore"))
                .coerceAtLeast(0))
    }
    var showMarks by rememberSaveable(book.id) { mutableStateOf(false) }
    var selectionOffset by rememberSaveable(book.id){mutableIntStateOf(-1)}
    var jumping by rememberSaveable(book.id) { mutableStateOf(false) }
    var jumpTo by rememberSaveable(book.id) { mutableFloatStateOf(0f) }
    fun send(action: String, value: Int = 0) {
        NativeReaderPlaybackService.send(context, action, book.id, value)
    }
    fun startSpeech() {
        if (!neuralActive && readingEngine == 2 && !phononReady) {
            engineMessage = NativeReaderInlineStrings.get(uiLanguage, "phononMissing")
            return
        }
        if (!neuralActive && readingEngine == 1 && !NativeVoiceCredentials(context).geminiReady()) {
            engineMessage = if(NativeVoiceCredentials(context).hasKey("gemini")) NativeReaderGeminiStrings.current(0,uiLanguage) else NativeReaderInlineStrings.get(uiLanguage, "geminiMissing")
            return
        }
        engineMessage = ""
        NativeReaderPlaybackService.start(context, book.id, audio = false,
            speedPercent = 0, // The service resolves the saved book and voice preferences.
            sleepMinutes = sleepMinutes[sleepIndex])
    }
    fun toggleSpeech() {
        if (playing) send(NativeReaderPlaybackService.ACTION_PAUSE)
        else if (active) send(NativeReaderPlaybackService.ACTION_PLAY)
        else startSpeech()
    }

    val chapters = remember(fullText) { ReaderNavigation.chapterStarts(fullText) }
    val pages = remember(fullText, book.format) { ReaderNavigation.pdfPageStarts(fullText, book.format) }
    val headings = remember(fullText) { ReaderNavigation.headingStarts(fullText) }
    val availableModes = NativeReaderPlaybackStrings.modes(uiLanguage, chapters.size > 1,
        hasPages = pages.size > 1, hasHeadings = headings.size > 1)
    // Audio synthesis keeps natural-length utterances in special navigation modes.
    val effectiveUnitType = unitType.takeIf { id -> availableModes.any { it.first == id } } ?: 1
    val ttsUnit = effectiveUnitType.takeIf { it in 0..2 } ?: 1
    val units = remember(fullText, ttsUnit) { ReaderUnits.split(fullText, ttsUnit) }
    val visibleMarks = if (active) playback.textMarks else book.marks
    val pauseMark = if(active) playback.pausedTextOffset else book.pausedTextOffset
    val displayOffset = if (active) playback.textOffset else offset
    val currentIndex = ReaderUnits.indexForOffset(units, displayOffset)
    val current = units.getOrNull(currentIndex)
    val preview = units.getOrNull(ReaderUnits.indexForOffset(units, previewOffset))
    val selectedModeIndex = availableModes.indexOfFirst { it.first == effectiveUnitType }
        .coerceAtLeast(0)
    val currentChapter = chapters.indexOfLast { it <= displayOffset }.coerceAtLeast(0)
    LaunchedEffect(active, playing, book.id) {
        if (active && !playing) previewOffset = playback.textOffset
    }

    fun setOffset(value: Int) {
        val next = value.coerceIn(0, fullText.length)
        offset = next
        previewOffset = next
        if (active) send(NativeReaderPlaybackService.ACTION_SEEK, next)
        else onUpdate(book.copy(offset = next))
    }

    fun moveOneUnit(forward: Boolean) {
        val live = NativeReaderPlaybackService.snapshot.value
        val here = if (live.bookId == book.id && live.kind == "text") live.textOffset else offset
        val target = when(effectiveUnitType) {
            3 -> if (forward) ReaderNavigation.nextWordStart(fullText, here)
                else ReaderNavigation.previousWordStart(fullText, here)
            4 -> ReaderNavigation.chapterStep(chapters, here, forward)
            5 -> ReaderNavigation.percentageStep(here, fullText.length, forward)
            6 -> ReaderNavigation.adjacentMark(visibleMarks, here, forward)
            7 -> ReaderNavigation.estimatedMinuteStep(fullText, here, forward, perBookRate)
            8 -> ReaderNavigation.chapterStep(pages, here, forward)
            9 -> ReaderNavigation.chapterStep(headings, here, forward)
            else -> if (units.isEmpty())null else {
                val index = ReaderUnits.indexForOffset(units,here)
                val adjacent = index + if(forward)1 else -1
                units.getOrNull(adjacent)?.start
            }
        }
        navigationNotice = if(target==null || target==here)nativeReaderNavigationLimit(uiLanguage) else ""
        if(target!=null && target!=here)setOffset(target)
    }

    fun saveBookmark() {
        if (bookmarkPending) return
        bookmarkMessage = ""
        val live = NativeReaderPlaybackService.snapshot.value
        if (live.bookId == book.id && live.kind == "text") {
            send(NativeReaderPlaybackService.ACTION_BOOKMARK)
            return
        }
        val mark = offset.coerceIn(0, fullText.length)
        bookmarkPending = true
        bookmarkScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    store.saveExplicitBookmark(book.id, textMark = mark)
                }
                result.book?.let { saved -> onBookmarkSaved(saved) }
                reportBookmark(result.outcome)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                reportBookmark(NativeReaderFeedback.Outcome.ERROR)
            } finally {
                bookmarkPending = false
            }
        }
    }

    val actions = NativeReaderPlaybackStrings.actions(uiLanguage)
    fun execute(which: Int) {
        when (which) {
            0 -> toggleSpeech()
            1 -> if (active) send(NativeReaderPlaybackService.ACTION_STOP)
            2, 3 -> moveOneUnit(which == 3)
            4 -> saveBookmark()
            5 -> jumping = true
        }
    }

    // Never start speaking from a stored setting merely because a document opened.
    // Explicit "Play" in the library remains the only automatic-start request.
    LaunchedEffect(book.id, startOnOpen) {
        if (startOnOpen && !playing) startSpeech()
    }

    if(selectionOffset>=0){
        NativeReaderSelectionScreen(fullText,selectionOffset,uiLanguage,onClose={selectionOffset=-1})
        return
    }
    profileEditVoice?.let { concreteVoice ->
        NativeReaderVoiceProfileSettings(speaker, concreteVoice, prefs, uiLanguage) {
            profileEditVoice = null
            if (followsVoiceSpeed) {
                val profile = NativeReaderVoiceProfiles.read(prefs.all,speaker.engineId(),concreteVoice)
                perBookRate = NativeReaderVoiceProfiles.rate(profile,null,prefs.getFloat("rate",rate))
            }
        }
        return
    }
    if (showPronunciation) {
        NativePronunciationSettings(english, onBack = { showPronunciation = false })
        return
    }
    if (showTools) {
        NativeReaderDocumentActions(book, english, current?.text.orEmpty(),
            initialAudioExport = openExportOnStart,
            navigationModes = availableModes,
            navigationUnit = effectiveUnitType,
            onUnitChange = { next ->
                unitType = next
                prefs.edit().putInt(unitPreferenceKey, next).apply()
                if (active) send(NativeReaderPlaybackService.ACTION_UNIT, next)
            },
            onOcrCompleted = onOcrCompleted,
            onBack = { showTools = false })
        return
    }

    val detailOpen = showAudio || showVisual || jumping
    val hasManualText = fullText.isNotEmpty()
    val openingFocus = presentationMode.openingFocus(startOnOpen, playing, hasManualText, brailleFocusText)
    LaunchedEffect(book.id, detailOpen, hasManualText) {
        if (!openingFocusApplied && !detailOpen) {
            // Apply once on actual document entry, not on audio updates or text movement.
            withFrameNanos { }
            val requester = when (openingFocus) {
                NativeReaderPresentation.Focus.PLAYBACK -> playbackFocusRequester
                NativeReaderPresentation.Focus.TEXT -> manualTextFocusRequester
                else -> titleFocusRequester
            }
            openingFocusApplied = requester.requestFocus()
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .semantics { isTraversalGroup = true }.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!detailOpen) {
        if (LocalNativeAdjustableMenus.current) {
        Text(
            book.title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth().focusRequester(titleFocusRequester)
                .clickable { execute(selectedAction) }.clearAndSetSemantics {
                heading()
                contentDescription = book.title
                stateDescription = NativeReaderPlaybackStrings.get(uiLanguage, "actionLabel") + ": " +
                    actions[selectedAction]
                progressBarRangeInfo = ProgressBarRangeInfo(
                    selectedAction.toFloat(), 0f..actions.lastIndex.toFloat(), actions.size - 2
                )
                setProgress { value ->
                    val before = selectedAction
                    selectedAction = NativeReaderGestureSteps.next(selectedAction, value, actions.lastIndex)
                    selectedAction != before
                }
                onClick(label = NativeReaderInlineStrings.get(uiLanguage, "readingAction")) {
                    execute(selectedAction)
                    true
                }
                customActions = actions.mapIndexed { i, label ->
                    CustomAccessibilityAction(label) { execute(i); true }
                }
            }
        )
        } else NativeReaderMenuTitle(book.title, actions, uiLanguage, Modifier.focusRequester(titleFocusRequester), ::execute)
        TextButton(onClick = {
            if (active) send(NativeReaderPlaybackService.ACTION_STOP)
            onBack()
        }) {
            Text(NativeReaderPlaybackStrings.get(uiLanguage, "back"))
        }
        if (manualPresentation && hasManualText) {
            NativeReaderManualText(
                text = fullText,
                position = previewOffset,
                presentation = presentationMode,
                language = uiLanguage,
                textSize = textSize,
                lineSpacing = lineSpacing,
                boldText = boldText,
                editablePosition = !playing,
                focusRequester = manualTextFocusRequester,
                onPosition = { next ->
                    if (!playing && next != previewOffset) setOffset(next)
                },
                onPreviousUnit = { moveOneUnit(false) },
                onNextUnit = { moveOneUnit(true) }
            )
        }
        Button(
            onClick = { toggleSpeech() },
            enabled = units.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().focusRequester(playbackFocusRequester).semantics {
                if(playing)customActions=listOf(
                    CustomAccessibilityAction(actions[2]){moveOneUnit(false);true},
                    CustomAccessibilityAction(actions[3]){moveOneUnit(true);true}
                )
            }
        ) {
            Text(
                if (playing) NativeReaderPlaybackStrings.get(uiLanguage, "pause")
                else NativeReaderPlaybackStrings.get(uiLanguage, "play")
            )
        }
        Button(onClick = { if (active) send(NativeReaderPlaybackService.ACTION_STOP) },
            modifier = Modifier.fillMaxWidth()) {
            Text(NativeReaderPlaybackStrings.get(uiLanguage, "stop"))
        }
        if(navigationNotice.isNotEmpty())Text(navigationNotice,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
        if (bookmarkMessage.isNotEmpty()) Text(bookmarkMessage,
            modifier = NativeReaderFeedback.announcementModifier(prefs))
        if (!neuralActive && !speaker.ready.value && readingEngine == 0) {
            Text(NativeReaderPlaybackStrings.get(uiLanguage, "initializing"))
        }

        // Show and announce the same complete message: never replace the
        // percentage with a content description that hides its value.
        Text(
            NativeReaderPlaybackStrings.get(uiLanguage, "progress") + ": " +
                ReaderUnits.percent(displayOffset, fullText.length) +
                NativeReaderPlaybackStrings.get(uiLanguage, "percentRead")
        )
        NativeReaderCustomizableControls(uiLanguage,listOf(
                NativeReaderLayoutControl("navigation",NativeReaderPlaybackStrings.get(uiLanguage,"moveBy")) {
        ReaderCompactChoice(
            NativeReaderPlaybackStrings.get(uiLanguage, "moveBy"),
            availableModes.map { it.second }, selectedModeIndex, english
        ) { choice ->
            val chosen = availableModes[choice].first
            unitType = chosen
            prefs.edit().putInt(unitPreferenceKey, chosen).apply()
            // Changing navigation must not change the saved reading offset.
            if (active) send(NativeReaderPlaybackService.ACTION_UNIT,
                chosen.takeIf { it in 0..2 } ?: 1)
        }
                },
                NativeReaderLayoutControl("position",NativeReaderInlineStrings.get(uiLanguage,"position")) {
        when (effectiveUnitType) {
            3 -> ReaderCompactOffsetPosition(
                label = NativeReaderInlineStrings.get(uiLanguage, "word"),
                valueLabel = ReaderNavigation.wordAt(fullText, displayOffset),
                current = displayOffset,
                maximum = fullText.length,
                english = english,
                onPrevious = { moveOneUnit(false) },
                onNext = { moveOneUnit(true) }
            )
            4 -> ReaderCompactPosition(
                label = NativeReaderInlineStrings.get(uiLanguage, "chapter"),
                current = currentChapter,
                count = chapters.size,
                english = english
            ) { chosen -> chapters.getOrNull(chosen)?.let { position -> setOffset(position) } }
            5 -> ReaderCompactOffsetPosition(
                label = NativeReaderInlineStrings.get(uiLanguage, "percentage"),
                valueLabel = ReaderUnits.percent(displayOffset, fullText.length).toString() + "%",
                current = ReaderUnits.percent(displayOffset, fullText.length),
                maximum = 100,
                english = english,
                onPrevious = { moveOneUnit(false) },
                onNext = { moveOneUnit(true) }
            )
            8, 9 -> {
                val boundaries = if (effectiveUnitType == 8) pages else headings
                val current = boundaries.indexOfLast { it <= displayOffset }
                val structuralLabel = when {
                    current < 0 -> nativeReaderExtraText(uiLanguage, 8)
                    effectiveUnitType == 8 -> ReaderNavigation.pdfPageNumberAt(fullText, boundaries[current])
                        ?.toString() ?: (current + 1).toString()
                    else -> "${current + 1} / ${boundaries.size}"
                }
                ReaderCompactOffsetPosition(
                    label = availableModes[selectedModeIndex].second,
                    valueLabel = structuralLabel,
                    current = current + 1, maximum = boundaries.size, english = english,
                    onPrevious = { moveOneUnit(false) },
                    onNext = { moveOneUnit(true) }
                )
            }
            6, 7 -> ReaderCompactOffsetPosition(
                label = NativeReaderInlineStrings.get(uiLanguage, "position"),
                valueLabel = ReaderUnits.percent(displayOffset, fullText.length).toString() + "%",
                current = ReaderUnits.percent(displayOffset, fullText.length),
                maximum = 100,
                english = english,
                onPrevious = { moveOneUnit(false) },
                onNext = { moveOneUnit(true) }
            )
            else -> ReaderCompactPosition(
                label = NativeReaderInlineStrings.get(uiLanguage, "positionBy") +
                    availableModes[selectedModeIndex].second.lowercase(),
                current = currentIndex,
                count = units.size,
                english = english
            ) { chosen -> units.getOrNull(chosen)?.let { unit -> setOffset(unit.start) } }
        }
                },
                NativeReaderLayoutControl("convert",NativeReaderPlaybackStrings.get(uiLanguage,"convert")) {
        TextButton(onClick = { showTools = true }, modifier = Modifier.fillMaxWidth()) {
            Text(NativeReaderPlaybackStrings.get(uiLanguage, "convert"))
        }
                },
                NativeReaderLayoutControl("select",nativeReaderSelectLabel(uiLanguage)) {
        TextButton(onClick={
            val live=NativeReaderPlaybackService.snapshot.value
            selectionOffset=(if(live.bookId==book.id && live.kind=="text") live.textOffset else offset).coerceIn(0,fullText.length)
            if(live.bookId==book.id && live.playing)send(NativeReaderPlaybackService.ACTION_PAUSE_QUIET)
        },modifier=Modifier.fillMaxWidth(),enabled=fullText.isNotEmpty()){Text(nativeReaderSelectLabel(uiLanguage))}
                },
                NativeReaderLayoutControl("speed",NativeReaderPlaybackStrings.get(uiLanguage,"speed")) {
        val speedOptions = NativeReaderVoiceProfiles.rates
        fun rateLabel(value: Float): String = String.format(java.util.Locale.forLanguageTag(uiLanguage), "%.2f", value)
        val preferred = if (!neuralActive && readingEngine == 0) NativeReaderVoiceProfiles.read(
            prefs.all, speaker.engineId(), speaker.profileVoiceName(voiceName).orEmpty()) else null
        val defaultRate = NativeReaderVoiceProfiles.rate(preferred, null, prefs.getFloat("rate",rate))
        val choices = listOf(readerVoiceProfileText(uiLanguage,20) + " (" + rateLabel(defaultRate) + ")") +
            speedOptions.map { rateLabel(it) }
        ReaderCompactChoice(
            NativeReaderPlaybackStrings.get(uiLanguage, "speed"), choices,
            if (followsVoiceSpeed) 0 else 1 + (speedOptions.indices.minByOrNull { index ->
                kotlin.math.abs(speedOptions[index] - perBookRate)
            } ?: 5), english
        ) { index ->
            followsVoiceSpeed = index == 0
            if (followsVoiceSpeed) {
                prefs.edit().remove("speed." + book.id).apply()
                perBookRate = defaultRate
            } else {
                perBookRate = speedOptions[index-1]
                prefs.edit().putFloat("speed." + book.id, perBookRate).apply()
            }
            if (active) send(NativeReaderPlaybackService.ACTION_SPEED,
                ((if (followsVoiceSpeed) prefs.getFloat("rate",rate) else perBookRate) * 100f).toInt())
        }
                },
                NativeReaderLayoutControl("sleep",NativeReaderPlaybackStrings.get(uiLanguage,"sleep")) {
        ReaderCompactChoice(
            NativeReaderPlaybackStrings.get(uiLanguage, "sleep"),
            sleepChoices, sleepIndex, english
        ) { index ->
            sleepIndex = index
            if (active) send(NativeReaderPlaybackService.ACTION_SLEEP, sleepMinutes[index])
        }
                },
                NativeReaderLayoutControl("audio",NativeReaderInlineStrings.get(uiLanguage,"audio")) {
        TextButton(onClick = { showAudio = true }) { Text(NativeReaderInlineStrings.get(uiLanguage,"audio")) }
                },
                NativeReaderLayoutControl("visual",NativeReaderInlineStrings.get(uiLanguage,"visual")) {
        TextButton(onClick = { showVisual = true }) { Text(NativeReaderInlineStrings.get(uiLanguage,"visual")) }
                }
        ))
        }
        if (showAudio) {
        TextButton(onClick = { showAudio = false }) {
            Text(NativeReaderPlaybackStrings.get(uiLanguage, "back"))
        }
        Text(NativeReaderInlineStrings.get(uiLanguage, "audio"),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() })
        if(neuralBookId!=null)ReaderNeuralVoiceSelectionControls(neuralBookId){
            neuralActive=neuralReadingRequested(context,neuralBookId)
            if(active){send(NativeReaderPlaybackService.ACTION_PAUSE_QUIET);send(NativeReaderPlaybackService.ACTION_VOICE)}
        }
        if(!neuralActive){
        ReaderCompactChoice(
            NativeReaderInlineStrings.get(uiLanguage, "engine"),
            if (phononReady) {
                listOf(NativeReaderInlineStrings.get(uiLanguage, "system"), "Gemini", "Phonon")
            } else {
                listOf(NativeReaderInlineStrings.get(uiLanguage, "system"), "Gemini")
            },
            readingEngine.coerceIn(0, if (phononReady) 2 else 1), english
        ) { chosen ->
            readingEngine = chosen
            prefs.edit().putInt("engine." + book.id, chosen).apply()
            if (active) send(NativeReaderPlaybackService.ACTION_VOICE)
        }
        if (readingEngine == 2 && phononReady) {
            if (phononVoices.isNotEmpty()) {
                ReaderCompactChoice(
                    NativeReaderInlineStrings.get(uiLanguage, "phononVoice"),
                    phononVoices,
                    phononVoices.indexOf(phononVoice).coerceAtLeast(0),
                    english
                ) { index ->
                    val chosenVoice = phononVoices[index]
                    phononVoice = chosenVoice
                    prefs.edit().putString("phonon.voice", chosenVoice).apply()
                    if (active) send(NativeReaderPlaybackService.ACTION_VOICE)
                }
            }
            Text(NativeReaderInlineStrings.get(uiLanguage, "phononHelp"))
        }
        if (readingEngine == 1) {
            ReaderCompactChoice(
                NativeReaderInlineStrings.get(uiLanguage, "voice"),
                NativeGeminiSpeech.voices, geminiVoiceIndex, english
            ) { selected ->
                geminiVoiceIndex = selected
                prefs.edit().putString("gemini.voice", NativeGeminiSpeech.voices[selected]).apply()
                if (active) send(NativeReaderPlaybackService.ACTION_VOICE)
            }
            Text(NativeReaderInlineStrings.get(uiLanguage, "geminiPrivacy"))
        }
        if (readingEngine == 1 && !NativeVoiceCredentials(context).geminiReady()) Text(NativeReaderGeminiStrings.current(0,uiLanguage))
        if (engineMessage.isNotEmpty()) Text(engineMessage)
            if (readingEngine == 0) NativeReaderVoicePicker(
                english = english,
                speaker = speaker,
                selectedVoice = voiceName,
                speed = perBookRate,
                filter = 0,
                onBeforePreview = {
                    if (active && playing) send(NativeReaderPlaybackService.ACTION_PAUSE_QUIET)
                },
                onVoiceSelected = { chosen ->
                    voiceName = chosen
                    prefs.edit().putString("voice." + book.id, chosen).apply()
                    if (active) send(NativeReaderPlaybackService.ACTION_VOICE)
                }
            )
            if (readingEngine == 0) {
                val concreteVoice = speaker.profileVoiceName(voiceName)
                if (concreteVoice != null && NativeReaderVoiceProfiles.key(speaker.engineId(),concreteVoice) != null) {
                    TextButton(onClick={ profileEditVoice=concreteVoice }) { Text(readerVoiceProfileText(uiLanguage,0)) }
                }
            }
            }
            TextButton(onClick = {
                if (active) send(NativeReaderPlaybackService.ACTION_PAUSE_QUIET)
                showPronunciation = true
            }) { Text(NativeReaderInlineStrings.get(uiLanguage, "pronunciation")) }
        }
        if (showVisual) {
            TextButton(onClick = { showVisual = false }) {
                Text(NativeReaderPlaybackStrings.get(uiLanguage, "back"))
            }
            Text(NativeReaderInlineStrings.get(uiLanguage, "visual"),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() })
            ReaderCompactChoice(
                NativeReaderInlineStrings.get(uiLanguage, "textSize"),
                (14..40 step 2).map { it.toString() }, textSize, english
            ) { textSize = it; prefs.edit().putInt("font." + book.id, it).apply() }
            ReaderCompactChoice(
                NativeReaderInlineStrings.get(uiLanguage, "lineSpacing"),
                listOf("lineNormal", "lineComfort", "lineWide").map { NativeReaderInlineStrings.get(uiLanguage, it) }, lineSpacing, english
            ) { lineSpacing = it; prefs.edit().putInt("spacing." + book.id, it).apply() }
            ReaderCompactChoice(
                NativeReaderInlineStrings.get(uiLanguage, "bold"),
                listOf("no", "yes").map { NativeReaderInlineStrings.get(uiLanguage, it) }, boldText, english
            ) { boldText = it; prefs.edit().putInt("bold." + book.id, it).apply() }
        }
        if (!detailOpen) TextButton(onClick = onDeleteRequest) {
            Text(NativeReaderInlineStrings.get(uiLanguage, "delete"))
        }
        if (!detailOpen) TextButton(onClick = { jumping = true }) {
            Text(NativeReaderPlaybackStrings.get(uiLanguage, "moreActions"))
        }
        if (jumping) {
            TextButton(onClick = {
                if (showMarks) showMarks = false else jumping = false
            }) { Text(NativeReaderPlaybackStrings.get(uiLanguage, "back")) }
            Text(if (showMarks) NativeReaderPlaybackStrings.get(uiLanguage, "bookmarks")
                else NativeReaderPlaybackStrings.get(uiLanguage, "moreActions"),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() })
            if (bookmarkMessage.isNotEmpty()) Text(bookmarkMessage,
                modifier = NativeReaderFeedback.announcementModifier(prefs))
            if (!showMarks) {
            Text(NativeReaderInlineStrings.get(uiLanguage, "goPosition"))
            Slider(
                value = jumpTo,
                onValueChange = { jumpTo = it.roundToInt().toFloat() },
                valueRange = 0f..100f,
                steps = 9,
                modifier = Modifier.semantics {
                    contentDescription = NativeReaderInlineStrings.get(uiLanguage, "positionPercent")
                    stateDescription = jumpTo.roundToInt().toString() + "%"
                }
            )
            Button(onClick = {
                setOffset((fullText.length * jumpTo / 100f).roundToInt())
            }) {
                Text(NativeReaderInlineStrings.get(uiLanguage, "go"))
            }
            Button(onClick = ::saveBookmark) {
                Text(NativeReaderPlaybackStrings.get(uiLanguage, "addBookmark"))
            }
            TextButton(onClick = { showMarks = true }) {
                Text(NativeReaderPlaybackStrings.get(uiLanguage, "bookmarks"))
            }
            }
            if (showMarks) {
                if (visibleMarks.isEmpty() && pauseMark==null) Text(NativeReaderPlaybackStrings.get(uiLanguage, "noBookmarks"))
                pauseMark?.let { mark ->
                    OutlinedButton(onClick={
                        setOffset(mark)
                        if (!playing && presentationMode.resumePauseBookmark()) {
                            if (active) send(NativeReaderPlaybackService.ACTION_PLAY) else startSpeech()
                        }
                    }){
                        Text(nativePauseBookmarkText(uiLanguage,2)+", "+ReaderUnits.percent(mark,fullText.length)+"%")
                    }
                }
                visibleMarks.forEach { mark ->
                    OutlinedButton(onClick = { setOffset(mark) }) {
                        Text(NativeReaderInlineStrings.get(uiLanguage, "goTo") +
                            ReaderUnits.percent(mark, fullText.length) + "%")
                    }
                }
            }
        }

        if (!detailOpen && !manualPresentation && preview != null) {
            Text(
                NativeReaderInlineStrings.get(uiLanguage, "readingText"),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                preview.text,
                fontSize = (14 + 2 * textSize).sp,
                lineHeight = (18 + 2 * textSize + 5 * lineSpacing).sp,
                fontWeight = if (boldText == 1) FontWeight.Bold else FontWeight.Normal
            )
        }

    }
}

/**
 * Manual reading exposes actual text ahead of audio controls. Braille uses a
 * native read-only Compose text field with a real selection/cursor; no synthetic
 * braille events or unsupported device claims. Windows preserve absolute offsets
 * and keep long books responsive instead of creating one enormous text node.
 */
@Composable
private fun NativeReaderManualText(
    text: String,
    position: Int,
    presentation: NativeReaderPresentation,
    language: String,
    textSize: Int,
    lineSpacing: Int,
    boldText: Int,
    editablePosition: Boolean,
    focusRequester: FocusRequester,
    onPosition: (Int) -> Unit,
    onPreviousUnit: () -> Unit,
    onNextUnit: () -> Unit
) {
    val safePosition = NativeReaderPresentation.boundary(text, position)
    val window = remember(text, safePosition) { NativeReaderPresentation.window(text, safePosition) }
    val continuous = presentation.continuousText()
    val visibleStart = if (continuous || safePosition == text.length) window.start else safePosition
    val fragment = remember(text, visibleStart, window.end) { text.substring(visibleStart, window.end) }
    val style = MaterialTheme.typography.bodyLarge.copy(
        fontSize = (14 + 2 * textSize).sp,
        lineHeight = (18 + 2 * textSize + 5 * lineSpacing).sp,
        fontWeight = if (boldText == 1) FontWeight.Bold else FontWeight.Normal
    )
    val label = NativeReaderInlineStrings.get(language, "readingText")
    val actions = NativeReaderPlaybackStrings.actions(language)
    val textModifier = Modifier.fillMaxWidth().focusRequester(focusRequester).semantics {
        if (editablePosition) customActions = listOf(
            CustomAccessibilityAction(actions[2]) { onPreviousUnit(); true },
            CustomAccessibilityAction(actions[3]) { onNextUnit(); true }
        )
    }
    if (continuous) {
        val cursor = (safePosition - window.start).coerceIn(0, fragment.length)
        OutlinedTextField(
            value = TextFieldValue(fragment, TextRange(cursor)),
            onValueChange = { changed ->
                if (editablePosition && changed.text == fragment && changed.selection.end != cursor) {
                    onPosition(NativeReaderPresentation.boundary(text, window.start + changed.selection.end))
                }
            },
            modifier = textModifier,
            label = { Text(label) },
            readOnly = true,
            textStyle = style,
            minLines = 5,
            maxLines = 12
        )
    } else {
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Text(fragment, style = style, modifier = textModifier.focusable())
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(
            enabled = editablePosition && window.start > 0,
            onClick = { onPosition(NativeReaderPresentation.window(text, window.start - 1).start) }
        ) { Text(NativeReaderSettingsStrings.get(language, "previousText")) }
        TextButton(
            enabled = editablePosition && window.end < text.length,
            onClick = { onPosition(window.end) }
        ) { Text(NativeReaderSettingsStrings.get(language, "nextText")) }
    }
}

internal fun nativeReaderNavigationLimit(language:String):String =
    listOf("No hay más recorrido en esa dirección.","No further navigation in that direction.",
        "Aucun déplacement supplémentaire dans cette direction.","Keine weitere Navigation in diese Richtung.",
        "Non è possibile avanzare oltre in questa direzione.","Não há mais percurso nessa direção.")
        .get(listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0))

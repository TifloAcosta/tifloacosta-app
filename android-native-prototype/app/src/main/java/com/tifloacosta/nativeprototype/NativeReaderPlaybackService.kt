package com.tifloacosta.nativeprototype

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaDataSource
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import java.io.File
import java.util.Locale
import java.util.UUID

data class NativePlaybackSnapshot(
    val bookId: String = "",
    val title: String = "",
    val kind: String = "",
    val playing: Boolean = false,
    val segment: Int = 0,
    val segmentCount: Int = 0,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val textOffset: Int = 0,
    val textLength: Int = 0,
    val error: String = "",
    val sleepMinutes: Int = 0,
    val audioMarks: List<ReaderAudioMark> = emptyList(),
    val textMarks: List<Int> = emptyList(),
    val synchronizedText: String = "",
    val pausedTextOffset: Int? = null,
    val pausedAudioMark: ReaderAudioMark? = null
)

internal data class ReaderBookmarkConfirmation(
    val bookId: String, val kind: String, val outcome: NativeReaderFeedback.Outcome
)

/** Single audio owner independent of Compose. Keeps DAISY and TTS alive on lock screen. */
class NativeReaderPlaybackService : Service(), TextToSpeech.OnInitListener {
    companion object {
        const val ACTION_START_AUDIO = "reader.START_AUDIO"
        const val ACTION_START_TEXT = "reader.START_TEXT"
        const val ACTION_PLAY = "reader.PLAY"
        const val ACTION_PAUSE = "reader.PAUSE"
        const val ACTION_PAUSE_QUIET = "reader.PAUSE_QUIET"
        const val ACTION_STOP = "reader.STOP"
        const val ACTION_TOGGLE = "reader.TOGGLE"
        const val ACTION_PREVIOUS = "reader.PREVIOUS"
        const val ACTION_NEXT = "reader.NEXT"
        const val ACTION_SKIP_BACK = "reader.SKIP_BACK"
        const val ACTION_SKIP_FORWARD = "reader.SKIP_FORWARD"
        const val ACTION_SEEK = "reader.SEEK"
        const val ACTION_SPEED = "reader.SPEED"
        const val ACTION_VOICE = "reader.VOICE"
        const val ACTION_SLEEP = "reader.SLEEP"
        const val ACTION_BOOKMARK = "reader.BOOKMARK"
        const val ACTION_SEGMENT = "reader.SEGMENT"
        const val ACTION_UNIT = "reader.UNIT"
        const val EXTRA_SPEED = "speedPercent"
        const val EXTRA_SLEEP = "sleepMinutes"
        const val EXTRA_START_SEGMENT = "startSegment"
        const val EXTRA_START_POSITION = "startPosition"
        const val EXTRA_BOOK = "bookId"
        const val EXTRA_VALUE = "value"
        val snapshot = MutableStateFlow(NativePlaybackSnapshot())
        // One-shot responses, never replay a confirmation when reopening a reader.
        internal val bookmarkConfirmations = MutableSharedFlow<ReaderBookmarkConfirmation>(extraBufferCapacity = 16)

        fun start(context: Context, bookId: String, audio: Boolean, speedPercent: Int = 100,
            sleepMinutes: Int = 0, segmentIndex: Int = -1, positionMs: Int = -1) {
            ContextCompat.startForegroundService(context,
                Intent(context, NativeReaderPlaybackService::class.java).apply {
                    action = if (audio) ACTION_START_AUDIO else ACTION_START_TEXT
                    putExtra(EXTRA_BOOK, bookId)
                    putExtra(EXTRA_SPEED, speedPercent)
                    putExtra(EXTRA_SLEEP, sleepMinutes)
                    putExtra(EXTRA_START_SEGMENT, segmentIndex)
                    putExtra(EXTRA_START_POSITION, positionMs)
                })
        }

        fun send(context: Context, action: String, bookId: String = "", value: Int = 0) {
            val command = Intent(context, NativeReaderPlaybackService::class.java).apply {
                this.action = action
                putExtra(EXTRA_BOOK, bookId)
                putExtra(EXTRA_VALUE, value)
            }
            // Only a user-started playback may create a new foreground service.
            if (action == ACTION_START_AUDIO || action == ACTION_START_TEXT) {
                ContextCompat.startForegroundService(context, command)
            } else if (snapshot.value.bookId.isNotBlank()) {
                context.startService(command)
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val store by lazy { NativeReaderStore(applicationContext) }
    private var session: MediaSession? = null
    private var manager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var focused = false
    private var foreground = false
    private var playbackWakeLock: PowerManager.WakeLock? = null
    private var lastWakeRefreshMs = 0L
    private var player: MediaPlayer? = null
    private val geminiWorker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var geminiEnabled = false
    private var phononEnabled = false
    private var neuralEnabled = false
    private val neuralPlayback by lazy { ReaderNeuralNativePlayback(applicationContext,audioAttributes) }
    private fun neuralRequested(id:String?):Boolean {
        val uuid=id?.let{runCatching{java.util.UUID.fromString(it)}.getOrNull()}?:return false
        return when(neuralPreferences(applicationContext).effective(uuid)){
            is ReaderNeuralSelection.Stored.Neural,ReaderNeuralSelection.Stored.Invalid->true
            else->false
        }
    }
    private fun speakNeural(){
        val current=book?:return
        val uuid=runCatching{java.util.UUID.fromString(current.id)}.getOrNull()
        if(uuid==null){pauseReading();publish("No se pudo completar el fragmento de voz.");return}
        neuralPlayback.start(text,uuid,textOffset,speed,{position->
            if(neuralEnabled&&book?.id==current.id){
                textOffset=position;persist();publish()
            }
        },{if(neuralEnabled&&book?.id==current.id)pauseReading()},
          {if(neuralEnabled&&book?.id==current.id){pauseReading();publish("No se pudo completar el fragmento de voz.")}})
    }
    private var phononReader: NativePhononReader? = null
    private data class PhononBlock(val start: Int, val end: Int, val data: ByteArray, val resumeFrame: Int = 0)
    private var phononGeneration = 0
    private var phononRenderBusy = false
    private var phononReady: PhononBlock? = null
    private var phononFailure: Pair<Int, String>? = null
    private var phononMedia: MediaPlayer? = null
    private var phononMediaReady = false
    private var phononActiveEnd = 0
    private var phononChunkLimit = 240
    private var phononLanguage = "en"
    private var phononVoice = ""
    private var phononSettingsFrozen = false
    private var phononDestroyed = false
    private var phononActive: PhononBlock? = null
    private var phononFrame = 0
    private val phononPlaybackGuard = ReaderPlaybackWatchdog()
    private val phononSynthesisGuard = ReaderSynthesisWatchdog()
    private var phononTimeoutRetries = 0
    private var phononRetryAt = 0L
    private var phononCheckpointIdentity: String? = null
    private var phononModelRevision: String? = null
    private var phononRestoreRequested = false
    private var phononRestoring = false
    private var phononMonitorScheduled = false
    private val phononMonitor = object : Runnable {
        override fun run() {
            phononMonitorScheduled = false
            if (phononDestroyed) return
            pollPhonon()
            schedulePhononMonitor()
        }
    }
    private fun schedulePhononMonitor() {
        if (!phononMonitorScheduled && !phononDestroyed &&
            (phononRenderBusy || (playing && phononEnabled))) {
            phononMonitorScheduled = true
            handler.postDelayed(phononMonitor, 1000)
        }
    }
    private var geminiGeneration = 0
    private var geminiRequest:NativeGeminiRequest?=null
    private fun invalidateGeminiRequest() { geminiGeneration++;geminiRequest?.cancel();geminiRequest=null }
    private var geminiAudioFile: File? = null
    private var geminiNextOffset = 0
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var systemDefaultVoice: android.speech.tts.Voice? = null
    private var systemVoiceProfile: NativeReaderVoiceProfiles.Profile? = null
    private var systemSpeakingRate = 1f
    private val systemSpeechWindow = ReaderSystemSpeechWindow()
    private var systemNextOffset = 0
    private var systemSpeechGeneration = 0
    private var systemRules = emptyList<PronunciationRule>()
    private var book: ReaderBook? = null
    private var kind = ""
    private var segments = emptyList<ReaderAudioSegment>()
    private var audioPaths = emptyList<File>()
    private var segmentIndex = 0
    private var positionMs = 0
    private var durationMs = 0
    private var text = ""
    private var units = emptyList<ReadingUnit>()
    private var textOffset = 0
    private var textUnit = 1
    private var speed = 1f
    private var voiceId = ""
    private var playing = false
    private val focusRecovery = NativeReaderAudioFocusRecovery()
    private val playbackLease = NativePlaybackArbiter.Lease(NativePlaybackArbiter.Source.READER) { pauseReading() }
    private var sleepDeadlineMs = 0L
    private val sleepExpiration = Runnable {
        if (sleepDeadlineMs > 0L && SystemClock.elapsedRealtime() >= sleepDeadlineMs) {
            sleepDeadlineMs = 0L
            pauseReading()
        }
    }

    /** A monotonic deadline survives pauses and does not depend on ticker cadence. */
    private fun setSleepTimer(minutes: Int) {
        handler.removeCallbacks(sleepExpiration)
        sleepDeadlineMs = if (minutes <= 0) 0L
            else SystemClock.elapsedRealtime() + minutes.coerceIn(0, 120) * 60_000L
        if (sleepDeadlineMs > 0L) {
            handler.postDelayed(sleepExpiration, minutes.coerceIn(0, 120) * 60_000L)
        }
        publish()
    }

    private fun remainingSleepMs(): Long =
        if (sleepDeadlineMs == 0L) 0L
        else (sleepDeadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        handler.post {
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    focusRecovery.cancel()
                    pauseReading()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    // TalkBack speech can cause multiple transient focus losses.
                    // Do not erase the pending resume when already paused.
                    focusRecovery.transientLoss(playing)
                    if (playing) pauseReading(releaseFocus = false)
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    if (focusRecovery.gained()) playReading()
                }
            }
        }
    }
    private val becomingNoisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                focusRecovery.cancel()
                pauseReading()
            }
        }
    }
    private var lastProgressWriteMs = 0L
    private val ticker = object : Runnable {
        override fun run() {
            if (playing) {
                val now = SystemClock.elapsedRealtime()
                if (sleepDeadlineMs > 0L && now >= sleepDeadlineMs) {
                    handler.removeCallbacks(sleepExpiration)
                    sleepDeadlineMs = 0L
                    pauseReading()
                    return
                }
                holdPlaybackWakeLock()
                if (kind == "audio") {
                    val observed = try { player?.currentPosition ?: positionMs }
                        catch (_: Exception) { positionMs }
                    positionMs = observed
                    val segment = segments.getOrNull(segmentIndex)
                    if (segment != null && segment.endMs > 0 &&
                        observed >= segment.endMs - 80) {
                        completeRecordedSegment()
                    } else {
                        publish()
                        // Notify UI every second but avoid a full metadata fsync
                        // every second on a long audiobook.
                        if (now - lastProgressWriteMs >= 10_000L) persist()
                    }
                } else if ((phononEnabled || !geminiEnabled) && now - lastProgressWriteMs >= 10_000L) {
                    persist()
                    publish()
                }
                handler.postDelayed(this, 1000)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        manager = getSystemService(AUDIO_SERVICE) as AudioManager
        // Foreground playback needs CPU uptime between short TTS utterances.
        // This does not keep the display on.
        playbackWakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TifloAcosta:TifloLectorPlayback")
            .apply { setReferenceCounted(false) }
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(
            NotificationChannel("tiflolector-playback", "TifloLector: reproducción",
                NotificationManager.IMPORTANCE_LOW)
        )
        session = MediaSession(this, "TifloLector").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { resumeReading() }
                override fun onPause() { pauseReading(markPause = true) }
                override fun onStop() { stopReading() }
                override fun onSkipToNext() { nextSegment() }
                override fun onSkipToPrevious() { previousSegment() }
                override fun onSeekTo(pos: Long) { seekTo(pos.toInt()) }
                override fun onFastForward() { if (kind == "text") nextSegment() else seekTo(positionMs + 30000) }
                override fun onRewind() { if (kind == "text") previousSegment() else seekTo(positionMs - 30000) }
            })
            isActive = true
        }
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(
            becomingNoisy, filter, Context.RECEIVER_NOT_EXPORTED
        ) else @Suppress("DEPRECATION") registerReceiver(becomingNoisy, filter)
        tts = TextToSpeech(applicationContext, this)
    }

    override fun onInit(status: Int) {
        handler.post {
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                        handler.post {
                            if (!isCurrentSystemSpeech(utteranceId)) return@post
                            val offset = systemSpeechWindow.range(utteranceId, start, end) ?: return@post
                            // Range starts are spoken-word beginnings, not completion.
                            // For pronunciation replacements, no mapping is invented.
                            if (offset >= textOffset && offset < text.length &&
                                !(offset > 0 && Character.isLowSurrogate(text[offset]) &&
                                    Character.isHighSurrogate(text[offset - 1]))) {
                                textOffset = offset
                            }
                        }
                    }
                    override fun onDone(utteranceId: String?) {
                        handler.post {
                            if (!isCurrentSystemSpeech(utteranceId)) return@post
                            val completed = systemSpeechWindow.finish(utteranceId) ?: return@post
                            if (!completed.silence) {
                                textOffset = completed.sourceEnd.coerceIn(0, text.length)
                                persist()
                            }
                            fillSystemLookahead()
                            if (playing) publish()
                        }
                    }
                    override fun onError(utteranceId: String?) {
                        handler.post {
                            failSystemSpeech(utteranceId, "La síntesis de voz no pudo continuar.")
                        }
                    }
                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        handler.post {
                            failSystemSpeech(utteranceId, "La síntesis de voz no pudo continuar.")
                        }
                    }
                })
                tts?.language = Locale.getDefault()
                systemDefaultVoice = tts?.voice
                if (playing && kind == "text" && !geminiEnabled && !phononEnabled && !neuralEnabled) speakCurrent()
            } else if (kind == "text") {
                publish("No se pudo inicializar el motor de voz de Android.")
                pauseReading()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_AUDIO, ACTION_START_TEXT -> {
                val id = intent.getStringExtra(EXTRA_BOOK).orEmpty()
                // Begin the foreground service immediately, before large book IO.
                showNotification(startForegroundNow = true)
                val desiredSegment = intent.getIntExtra(EXTRA_START_SEGMENT, -1)
                val desiredPosition = intent.getIntExtra(EXTRA_START_POSITION, -1)
                openBook(id, if (intent.action == ACTION_START_AUDIO) "audio" else "text",
                    desiredSegment, desiredPosition)
                val requestedSpeed = intent.getIntExtra(EXTRA_SPEED, 0)
                if (requestedSpeed != 0) {
                    speed = (requestedSpeed / 100f).coerceIn(.6f, 2f)
                    if (kind == "audio" && playing) applyRecordedAudioSpeed()
                }
                setSleepTimer(intent.getIntExtra(EXTRA_SLEEP, 0))
            }
            ACTION_PLAY -> resumeReading()
            ACTION_PAUSE -> pauseReading(markPause = true)
            ACTION_PAUSE_QUIET -> pauseReading()
            ACTION_TOGGLE -> if (playing) pauseReading(markPause = true) else resumeReading()
            ACTION_STOP -> stopReading()
            ACTION_PREVIOUS -> previousSegment()
            ACTION_NEXT -> nextSegment()
            ACTION_SKIP_BACK -> seekTo(positionMs - 30000)
            ACTION_SKIP_FORWARD -> seekTo(positionMs + 30000)
            ACTION_SEEK -> seekTo(intent.getIntExtra(EXTRA_VALUE, 0))
            ACTION_SPEED -> {
                val n = intent.getIntExtra(EXTRA_VALUE, 100)
                speed = (n / 100f).coerceIn(.6f, 2f)
                if (kind == "audio" && playing) applyRecordedAudioSpeed()
                if (kind == "text" && playing) speakCurrent()
                publish()
            }
            ACTION_VOICE -> if (kind == "text") {
                val prefs = getSharedPreferences("native-reader-preferences", MODE_PRIVATE)
                val oldEngine = if (phononEnabled) 2 else if (geminiEnabled) 1 else 0
                val oldNeural=neuralEnabled
                neuralEnabled=neuralRequested(book?.id)
                val selectedEngine = prefs.getInt("engine." + book?.id, 0)
                geminiEnabled = !neuralEnabled && selectedEngine == 1
                phononEnabled = !neuralEnabled && selectedEngine == 2 &&
                    NativePhononReader.isAvailable(applicationContext)
                if(oldNeural)neuralPlayback.stop()
                if (oldEngine != selectedEngine || oldNeural != neuralEnabled) {
                    resetPhononBuffer(discardCheckpoint = true)
                    invalidateGeminiRequest()
                    player?.release()
                    player = null
                    NativeTemporaryCache.release(geminiAudioFile)
                    geminiAudioFile = null
                    tts?.stop()
                }
                voiceId = prefs.getString("voice." + book?.id,
                    prefs.getString("voice", "")).orEmpty()
                speed = prefs.getFloat("speed." + book?.id, prefs.getFloat("rate",1f))
                // Changing a Phonon voice while a segment plays must stop the
                // former synthesis before a new request begins at the same cursor.
                if (phononEnabled) {
                    resetPhononBuffer(discardCheckpoint = true)
                }
                // An active voice change takes effect at the current text offset.
                if (playing) speakCurrent()
                publish()
            }
            ACTION_SLEEP -> {
                setSleepTimer(intent.getIntExtra(EXTRA_VALUE, 0))
            }
            ACTION_BOOKMARK -> bookmark(intent.getStringExtra(EXTRA_BOOK).orEmpty())
            ACTION_SEGMENT -> if (kind == "audio") openSegment(
                intent.getIntExtra(EXTRA_VALUE, segmentIndex).coerceIn(
                    0, segments.lastIndex.coerceAtLeast(0)
                )
            )
            ACTION_UNIT -> if (kind == "text") {
                textUnit = intent.getIntExtra(EXTRA_VALUE, textUnit).let { if (it in 0..2) it else 1 }
                units = ReaderUnits.split(text, textUnit)
                if (playing) speakCurrent()
                persist()
            }
        }
        return START_NOT_STICKY
    }

    private fun openBook(id: String, target: String, desiredSegment: Int = -1, desiredPosition: Int = -1) {
        val found = store.list().firstOrNull { it.id == id }
        if (found == null) {
            publish("No se encontró el libro en Mi biblioteca.")
            stopReading()
            return
        }
        if (book?.id == id && kind == target) {
            if (target == "audio" && desiredSegment in segments.indices) {
                pauseReading()
                openSegment(desiredSegment, desiredPosition.coerceAtLeast(0))
            }
            playReading()
            return
        }
        pauseReading()
        if(neuralEnabled)neuralPlayback.stop()
        invalidateGeminiRequest()
        resetPhononBuffer()
        player?.release()
        player = null
        NativeTemporaryCache.release(geminiAudioFile)
        geminiAudioFile = null
        clearSystemSpeech()
        tts?.stop()
        book = found
        kind = target
        speed = 1f
        handler.removeCallbacks(sleepExpiration)
        sleepDeadlineMs = 0L
        val prefs = getSharedPreferences("native-reader-preferences", 0)
        val chosenEngine = if (target == "text") prefs.getInt("engine." + id, 0) else 0
        neuralEnabled=target=="text"&&neuralRequested(id)
        geminiEnabled = !neuralEnabled && chosenEngine == 1
        phononEnabled = !neuralEnabled && chosenEngine == 2 &&
            NativePhononReader.isAvailable(applicationContext)
        if (target == "audio") {
            audioPaths = store.audioFiles(found)
            segments = found.audioSegments.ifEmpty {
                audioPaths.indices.map { ReaderAudioSegment(it) }
            }
            // Never compact a damaged track list: subsequent SMIL indexes
            // would silently refer to a different file.
            if (audioPaths.size != found.tracks.size || segments.isEmpty() ||
                segments.any { it.fileIndex !in audioPaths.indices }) {
                book = null
                kind = ""
                stopReading()
                snapshot.value = NativePlaybackSnapshot(error="El audiolibro no contiene todas las pistas reproducibles.")
                return
            }
            val explicit = desiredSegment in segments.indices
            segmentIndex = if (explicit) desiredSegment else found.trackIndex.coerceIn(0, segments.lastIndex)
            positionMs = if (explicit) desiredPosition.coerceAtLeast(0) else found.audioPositionMs
        } else {
            text = store.read(found)
            val presentation = NativeReaderPresentation.fromStored(prefs.getInt(NativeReaderPresentation.PREFERENCE, 0))
            val unitKey = if (presentation == NativeReaderPresentation.BRAILLE)
                NativeReaderPresentation.BRAILLE_UNIT else "unit." + id
            textUnit = prefs.getInt(unitKey, prefs.getInt("unit", 1))
                .let { if (it in 0..2) it else 1 }
            units = ReaderUnits.split(text, textUnit)
            textOffset = found.offset.coerceIn(0, text.length)
            speed = prefs.getFloat("speed." + id, prefs.getFloat("rate", 1f))
            voiceId = prefs.getString("voice." + id, prefs.getString("voice", "")).orEmpty()
            if (units.isEmpty()) {
                publish("Este documento no contiene texto para reproducir.")
                stopReading()
                return
            }
        }
        phononRestoreRequested = phononEnabled && target == "text"
        playReading()
    }

    private fun focusAudio(): Boolean {
        if (focused) return true
        val mgr = manager ?: return false
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(audioAttributes)
            .setAcceptsDelayedFocusGain(false)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(focusListener, handler).build()
        val response = mgr.requestAudioFocus(request)
        if (response == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            focusRequest = request
            focused = true
            return true
        }
        publish("No se ha podido obtener el control del audio.")
        return false
    }

    private fun resumeReading() {
        if (book == null) {
            val last = snapshot.value
            if (last.bookId.isNotBlank() && last.kind in setOf("text", "audio")) {
                showNotification(startForegroundNow = true)
                openBook(last.bookId, last.kind)
            }
        } else playReading()
    }

    private fun holdPlaybackWakeLock() {
        val now = SystemClock.elapsedRealtime()
        if (lastWakeRefreshMs == 0L || now - lastWakeRefreshMs >= 4 * 60_000L ||
            playbackWakeLock?.isHeld != true) {
            // Bounded lease renewed during active playback to avoid leaks.
            try {
                playbackWakeLock?.acquire(10 * 60_000L)
                lastWakeRefreshMs = now
            } catch (_: SecurityException) { }
        }
    }

    private fun releasePlaybackWakeLock() {
        try {
            if (playbackWakeLock?.isHeld == true) playbackWakeLock?.release()
        } catch (_: RuntimeException) { }
        lastWakeRefreshMs = 0L
    }

    private fun playReading() {
        if (book == null || playing) return
        // A foreground service must be active before acquiring focus on API 35+.
        showNotification(startForegroundNow = true)
        if (!focusAudio()) {
            stopForegroundIfIdle()
            return
        }
        NativePlaybackOwner.arbiter.claim(playbackLease)
        playing = true
        holdPlaybackWakeLock()
        if (kind == "audio") {
            if (player == null) openSegment(segmentIndex, positionMs)
            else try { player?.start(); applyRecordedAudioSpeed() }
            catch (_: Exception) { openSegment(segmentIndex, positionMs) }
            if (!playing) return
        } else if (neuralEnabled) {
            if(neuralPlayback.hasWork)neuralPlayback.resume() else speakNeural()
            if(!playing)return
        } else if (phononEnabled) {
            if (phononSynthesisGuard.blocked) {
                pauseReading(); publish("No se pudo reproducir Phonon."); return
            }
            phononActive?.let { block ->
                releasePhononMedia()
                startPhononMedia(block, phononFrame)
            }
            speakPhonon()
            if (!playing) return
        } else if (geminiEnabled) {
            if (player != null) try { player?.start() } catch (_: Exception) { speakCurrent() }
            else speakCurrent()
        } else if (ttsReady) speakCurrent()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 1000)
        publish()
    }

    /** Setting a nonzero MediaPlayer speed on a prepared or paused player
     * implicitly starts it. Never apply rate changes until playback is intended. */
    private fun applyRecordedAudioSpeed() {
        if (!playing || kind != "audio") return
        val media = player ?: return
        try { media.playbackParams = media.playbackParams.setSpeed(speed) }
        catch (_: Exception) {}
    }

    private fun sampleRecordedAudioPosition() {
        if (kind != "audio") return
        val media = player ?: return
        val segment = segments.getOrNull(segmentIndex)
        val minimum = segment?.startMs?.coerceIn(0,durationMs) ?: 0
        val maximum = segment?.endMs?.takeIf { it > minimum }
            ?.coerceAtMost(durationMs) ?: durationMs
        positionMs = try { media.currentPosition.coerceIn(minimum,maximum) }
            catch (_: Exception) { positionMs }
    }

    private fun completeRecordedSegment() {
        if (!playing || kind != "audio") return
        if (segmentIndex < segments.lastIndex) {
            openSegment(segmentIndex + 1)
            return
        }
        val segment = segments.getOrNull(segmentIndex)
        val endpoint = segment?.endMs?.takeIf { it > segment.startMs }
            ?.coerceAtMost(durationMs) ?: durationMs
        // Some players reset currentPosition at natural EOF. Save the verified
        // clip/file endpoint instead of sampling a reset or unrelated audio.
        val completed = player
        player = null
        positionMs = endpoint.coerceAtLeast(0)
        runCatching { completed?.release() }
        pauseReading()
    }

    private fun openSegment(index: Int, position: Int = 0) {
        val segment = segments.getOrNull(index) ?: return
        val file = audioPaths.getOrNull(segment.fileIndex) ?: return
        var candidate: MediaPlayer? = null
        try {
            val previous = player
            player = null
            previous?.release()
            val media = MediaPlayer()
            candidate = media
            media.setAudioAttributes(audioAttributes)
            media.setDataSource(file.absolutePath)
            media.prepare()
            media.setOnCompletionListener {
                // A released player can still have a queued completion callback.
                if (player !== media || kind != "audio" || !playing || segmentIndex != index)
                    return@setOnCompletionListener
                completeRecordedSegment()
            }
            durationMs = media.duration
            segmentIndex = index
            val minimum = segment.startMs.coerceAtLeast(0)
            val maximum = segment.endMs.takeIf { it > minimum }
                ?.coerceAtMost(durationMs) ?: durationMs
            positionMs = (if (position > 0) position else minimum).coerceIn(minimum, maximum)
            media.seekTo(positionMs)
            player = media
            if (playing && positionMs >= maximum && maximum > minimum) {
                completeRecordedSegment()
                return
            }
            if (playing) {
                media.start()
                applyRecordedAudioSpeed()
            }
            persist()
        } catch (e: Exception) {
            if (player === candidate) player = null
            runCatching { candidate?.release() }
            pauseReading()
            publish("No se pudo reproducir la pista de audio.")
        }
    }

    private fun systemSpeechAllowed(): Boolean =
        playing && focused && kind == "text" && !geminiEnabled && !phononEnabled && !neuralEnabled && ttsReady

    private fun isCurrentSystemSpeech(utteranceId: String?): Boolean =
        systemSpeechAllowed() && systemSpeechWindow.isCurrent(utteranceId)

    private fun clearSystemSpeech() {
        systemSpeechGeneration++
        systemSpeechWindow.clear()
        systemNextOffset = textOffset
    }

    private fun failSystemSpeech(utteranceId: String?, message: String) {
        if (!systemSpeechAllowed() || !systemSpeechWindow.contains(utteranceId)) return
        // A failure in a queued future utterance must not skip the current one.
        clearSystemSpeech()
        pauseReading()
        publish(message)
    }

    private fun speakCurrent() {
        if (!playing || (!ttsReady && !geminiEnabled && !phononEnabled && !neuralEnabled)) return
        // Invalidate queued utterances before changing engine/voice/position.
        clearSystemSpeech()
        tts?.stop()
        if(neuralEnabled){speakNeural();return}
        if (phononEnabled) {
            resetPhononBuffer(discardCheckpoint = true)
            freezePhononSettings()
            speakPhonon()
            return
        }
        if (geminiEnabled) {
            speakGemini()
            return
        }
        val prefs = getSharedPreferences("native-reader-preferences", MODE_PRIVATE)
        val engine = tts ?: return
        val selected = if (voiceId.isBlank()) systemDefaultVoice
            else engine.voices?.firstOrNull { it.name == voiceId } ?: systemDefaultVoice
        if (selected != null && engine.setVoice(selected) != TextToSpeech.SUCCESS) {
            systemDefaultVoice?.let { engine.setVoice(it) }
        }
        // Key the profile to the voice actually selected by this engine.
        systemVoiceProfile = NativeReaderVoiceProfiles.read(prefs.all, engine.defaultEngine.orEmpty(),
            engine.voice?.name.orEmpty())
        val explicitSpeed = book?.id?.let { id -> (prefs.all["speed.$id"] as? Float) }
        systemSpeakingRate = NativeReaderVoiceProfiles.rate(systemVoiceProfile, explicitSpeed, speed)
        engine.setSpeechRate(systemSpeakingRate)
        engine.setPitch(systemVoiceProfile?.pitch ?: prefs.getFloat("pitch", 1f).coerceIn(.6f, 1.6f))
        systemRules = NativePronunciationStore(applicationContext).read()
        fillSystemLookahead()
        if (playing) publish()
    }

    private fun systemBoundary(from:Int, unitEnd:Int, maxChars:Int):Int {
        var limit = (from.toLong()+maxChars).coerceAtMost(unitEnd.toLong()).toInt()
        if (limit < text.length && limit > from &&
            Character.isHighSurrogate(text[limit - 1]) && Character.isLowSurrogate(text[limit])) {
            limit = if (limit-1 > from) limit-1 else (limit+1).coerceAtMost(text.length)
        }
        if (systemVoiceProfile != null) {
            val boundary = NativeReaderVoiceProfiles.profileBoundary(text, from, limit)
            if (boundary < limit) return boundary
        }
        val punctuation=(from until limit).firstOrNull { index ->
            text[index] in ",;:.!?" && (index+1==text.length || text[index+1].isWhitespace())
        }
        if(punctuation!=null) return punctuation+1
        if(limit>=unitEnd) return limit
        return (limit downTo (from+maxChars/2).coerceAtMost(limit))
            .firstOrNull { it>from && text[it-1].isWhitespace() } ?: limit
    }

    /** Two speech requests (plus native silence) may be queued ahead. No
     * Handler delay is needed between punctuation fragments with screen locked. */
    private fun fillSystemLookahead() {
        if (!systemSpeechAllowed()) return
        val engine=tts ?: return
        val prefs=getSharedPreferences("native-reader-preferences", MODE_PRIVATE)
        val maxInput=TextToSpeech.getMaxSpeechInputLength().coerceAtLeast(1)
        var iterations=0
        while(systemSpeechWindow.canAddSpeech && systemNextOffset<text.length && iterations++<64) {
            var from=systemNextOffset.coerceIn(0,text.length)
            if(from in 1 until text.length && Character.isLowSurrogate(text[from]) &&
                Character.isHighSurrogate(text[from-1])) from--
            var index=ReaderUnits.indexForOffset(units,from)
            while(index<units.size && units[index].end<=from) index++
            val unit=units.getOrNull(index)
            if (unit == null) { systemNextOffset=text.length; break }
            // ReaderUnits deliberately omits technical page-marker lines.
            from=maxOf(from,unit.start)
            if(from in 1 until text.length && Character.isLowSurrogate(text[from]) &&
                Character.isHighSurrogate(text[from-1])) from--
            val unitEnd=unit.end.coerceIn(from+1,text.length)
            var limit=minOf(800,maxInput)
            var end=systemBoundary(from,unitEnd,limit)
            var raw=text.substring(from,end)
            var trimmed=raw.trimStart()
            var output=NativePronunciation.apply(ReaderSpeechMarkers.forNarration(trimmed),systemRules)
            while(output.length>maxInput && limit>2) {
                limit=(limit/2).coerceAtLeast(2)
                end=systemBoundary(from,unitEnd,limit)
                raw=text.substring(from,end)
                trimmed=raw.trimStart()
                output=NativePronunciation.apply(ReaderSpeechMarkers.forNarration(trimmed),systemRules)
            }
            if(end<=from || output.length>maxInput) {
                pauseReading(); publish("La síntesis de voz no pudo comenzar."); return
            }
            systemNextOffset=end
            if(output.isBlank()) continue
            val mappedStart=if(output==trimmed) from+raw.length-trimmed.length else null
            val id=UUID.randomUUID().toString()
            val mode=if(systemSpeechWindow.empty) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            systemSpeechWindow.append(ReaderSystemSpeechWindow.Entry(id,end,mappedStart,output.length))
            val params = systemVoiceProfile?.let { profile ->
                android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, profile.volume) }
            }
            if(engine.speak(output,mode,params,id)!=TextToSpeech.SUCCESS) {
                failSystemSpeech(id,"La síntesis de voz no pudo comenzar.");return
            }
            val pause = systemVoiceProfile?.let { profile ->
                NativeReaderVoiceProfiles.pause(profile, NativeReaderVoiceProfiles.boundarySign(text, end))
            } ?: when(text[end-1]) {
                ',', ';', ':' -> prefs.getInt("pause.comma",200).coerceIn(0,2000).toLong()
                '.', '!', '?' -> prefs.getInt("pause.period",400).coerceIn(0,3000).toLong()
                else -> 0L
            }
            if(pause>0 && end<text.length && systemSpeechWindow.canAddSilence) {
                val silenceId=UUID.randomUUID().toString()
                systemSpeechWindow.append(ReaderSystemSpeechWindow.Entry(silenceId,end,null,0,true))
                if(engine.playSilentUtterance(pause,TextToSpeech.QUEUE_ADD,silenceId)!=TextToSpeech.SUCCESS) {
                    failSystemSpeech(silenceId,"La síntesis de voz no pudo continuar.");return
                }
            }
        }
        if(systemSpeechWindow.empty) {
            if(systemNextOffset>=text.length) {
                textOffset=text.length
                pauseReading()
            } else {
                val generation=systemSpeechGeneration
                handler.post { if(generation==systemSpeechGeneration) fillSystemLookahead() }
            }
        }
    }

    private fun freezePhononSettings() {
        val prefs = getSharedPreferences("native-reader-preferences", MODE_PRIVATE)
        phononLanguage = prefs.getString("phonon.language", "en").orEmpty()
        phononVoice = prefs.getString("phonon.voice", "").orEmpty()
        phononModelRevision = NativePhononModelStore.resumeRevision(applicationContext)
        phononCheckpointIdentity = book?.id?.let { id ->
            phononModelRevision?.let { revision ->
                ReaderPhononCheckpoint.identity(id, text, revision, phononVoice, phononLanguage)
            }
        }
        phononSettingsFrozen = true
    }

    private fun releasePhononMedia() {
        val old = phononMedia
        phononMedia = null
        phononMediaReady = false
        try { old?.release() } catch (_: Exception) {}
    }

    private fun resetPhononBuffer(discardCheckpoint: Boolean = false) {
        if (discardCheckpoint) ReaderPhononCheckpointStore.invalidate(applicationContext)
        phononGeneration++
        phononSynthesisGuard.cancel(SystemClock.elapsedRealtime())
        phononReader?.stop()
        releasePhononMedia()
        phononActive = null
        phononFrame = 0
        phononPlaybackGuard.clear()
        phononTimeoutRetries = 0
        phononRetryAt = 0L
        phononReady = null
        phononFailure = null
        phononActiveEnd = 0
        phononChunkLimit = 240
        phononSettingsFrozen = false
        phononCheckpointIdentity = null
        phononModelRevision = null
        phononRestoreRequested = false
        phononRestoring = false
        // Do not clear phononRenderBusy: only the terminal callback can do that.
    }

    private fun failPhonon(message: String) {
        resetPhononBuffer()
        pauseReading()
        publish(message)
    }

    private fun phononBoundary(from: Int): Int {
        var max = (from.toLong() + phononChunkLimit).coerceAtMost(text.length.toLong()).toInt()
        if (max < text.length && max > from &&
            Character.isHighSurrogate(text[max - 1]) && Character.isLowSurrogate(text[max])) {
            max = if (max - 1 > from) max - 1 else max + 1
        }
        if (max == text.length) return max
        return (max downTo (from + phononChunkLimit / 2).coerceAtMost(max))
            .firstOrNull { it > from && text[it - 1].isWhitespace() } ?: max
    }

    private fun samplePhononFrame() {
        val block = phononActive ?: return
        val media = phononMedia ?: return
        if (!phononMediaReady) return
        val total = (block.data.size - 44) / 2
        val observed = try { media.currentPosition.toLong() * 24L } catch (_: Exception) { return }
        val safe = observed.coerceIn(0L, (total - 1).toLong()).toInt()
        if (safe >= phononFrame) {
            phononFrame = safe
            phononPlaybackGuard.sample(safe, SystemClock.elapsedRealtime())
        }
    }

    private fun pollPhonon() {
        val now = SystemClock.elapsedRealtime()
        when (phononSynthesisGuard.poll(now)) {
            ReaderSynthesisWatchdog.Action.CANCEL -> phononReader?.stop()
            ReaderSynthesisWatchdog.Action.BLOCKED -> if (playing && phononEnabled) {
                pauseReading(); publish("No se pudo reproducir Phonon.")
            }
            ReaderSynthesisWatchdog.Action.NONE -> Unit
        }
        if (!playing || !phononEnabled || !focused) return
        samplePhononFrame()
        handlePhononPlayback(phononPlaybackGuard.poll(now))
        speakPhonon()
    }

    private fun handlePhononPlayback(action: ReaderPlaybackWatchdog.Action) {
        if (!playing || !phononEnabled || !focused) return
        when (action) {
            ReaderPlaybackWatchdog.Action.None -> Unit
            ReaderPlaybackWatchdog.Action.ReleaseForRetry -> {
                phononFrame = maxOf(phononFrame, phononPlaybackGuard.frame)
                releasePhononMedia()
            }
            is ReaderPlaybackWatchdog.Action.Restart ->
                phononActive?.let { startPhononMedia(it, action.frame, fresh = false) }
            ReaderPlaybackWatchdog.Action.GiveUp -> {
                phononFrame = maxOf(phononFrame, phononPlaybackGuard.frame)
                releasePhononMedia()
                pauseReading(); publish("No se pudo reproducir Phonon.")
            }
        }
    }

    private fun startPhononMedia(block: PhononBlock, frame: Int = 0, fresh: Boolean = true) {
        if (!playing || !focused || !phononEnabled) return
        if (phononModelRevision != NativePhononModelStore.resumeRevision(applicationContext)) {
            ReaderPhononCheckpointStore.invalidate(applicationContext)
            failPhonon("No se pudo reproducir Phonon."); return
        }
        val total = (block.data.size - 44) / 2
        if (total <= 0 || frame !in 0 until total) { failPhonon("No se pudo reproducir Phonon."); return }
        phononActive = block
        phononFrame = frame
        if (fresh) phononPlaybackGuard.begin(frame, total, SystemClock.elapsedRealtime())
        val generation = phononGeneration
        val media = try { MediaPlayer() }
            catch (_: Exception) {
                handlePhononPlayback(phononPlaybackGuard.failure(SystemClock.elapsedRealtime()))
                return
            }
        phononMedia = media
        phononMediaReady = false
        phononActiveEnd = block.end
        fun ready() {
            if (generation != phononGeneration || phononMedia !== media) return
            phononMediaReady = true
            if (playing && focused && phononEnabled) {
                try {
                    media.start()
                    phononPlaybackGuard.started(SystemClock.elapsedRealtime())
                    speakPhonon()
                } catch (_: Exception) {
                    handlePhononPlayback(phononPlaybackGuard.failure(SystemClock.elapsedRealtime()))
                }
            }
        }
        try {
            media.setAudioAttributes(audioAttributes)
            // Private in-memory audio; no temporary cleartext file or HTTP.
            media.setDataSource(object : MediaDataSource() {
                override fun getSize(): Long = block.data.size.toLong()
                override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                    if (position < 0 || position >= block.data.size) return -1
                    val count = minOf(size, block.data.size - position.toInt())
                    block.data.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
                    return count
                }
                override fun close() {}
            })
            media.setOnSeekCompleteListener { ready() }
            media.setOnPreparedListener {
                if (generation != phononGeneration || phononMedia !== media) return@setOnPreparedListener
                if (frame >= 24) {
                    try {
                        if (Build.VERSION.SDK_INT >= 26) media.seekTo((frame / 24).toLong(), MediaPlayer.SEEK_CLOSEST)
                        else @Suppress("DEPRECATION") media.seekTo(frame / 24)
                    } catch (_: Exception) {
                        if (playing) handlePhononPlayback(phononPlaybackGuard.failure(SystemClock.elapsedRealtime()))
                        else releasePhononMedia()
                    }
                } else ready()
            }
            media.setOnCompletionListener {
                if (generation != phononGeneration || phononMedia !== media) return@setOnCompletionListener
                releasePhononMedia()
                phononActive = null
                phononFrame = 0
                phononPlaybackGuard.clear()
                ReaderPhononCheckpointStore.invalidate(applicationContext)
                textOffset = block.end
                persist()
                val wasPlaying = playing
                if (playing) speakPhonon()
                if (playing || !wasPlaying) publish()
            }
            media.setOnErrorListener { _, _, _ ->
                if (generation == phononGeneration && phononMedia === media) {
                    if (playing) handlePhononPlayback(phononPlaybackGuard.failure(SystemClock.elapsedRealtime()))
                    else releasePhononMedia()
                }
                true
            }
            media.prepareAsync()
        } catch (_: Exception) {
            handlePhononPlayback(phononPlaybackGuard.failure(SystemClock.elapsedRealtime()))
        }
    }

    private fun speakPhonon() {
        if (!playing || !focused || !phononEnabled || kind != "text" || phononDestroyed) return
        if (!phononSettingsFrozen) freezePhononSettings()
        // Schedule at most one poll; continue monitoring cancelled native work.
        schedulePhononMonitor()
        if (phononRestoreRequested) {
            phononRestoreRequested = false
            if (textOffset in 1 until text.length &&
                Character.isLowSurrogate(text[textOffset]) && Character.isHighSurrogate(text[textOffset - 1])) textOffset--
            val identity = phononCheckpointIdentity
            if (identity != null) {
                phononRestoring = true
                val generation = phononGeneration
                val cursor = textOffset
                ReaderPhononCheckpointStore.load(applicationContext, identity, cursor) { saved ->
                    if (phononDestroyed || generation != phononGeneration || !phononEnabled) return@load
                    phononRestoring = false
                    if (saved != null && textOffset == cursor && saved.end <= text.length &&
                        !(saved.end < text.length && Character.isHighSurrogate(text[saved.end - 1]) &&
                            Character.isLowSurrogate(text[saved.end])) &&
                        !text.substring(saved.start, saved.end).isBlank() &&
                        phononModelRevision == NativePhononModelStore.resumeRevision(applicationContext)) {
                        phononReady = PhononBlock(saved.start, saved.end, saved.data, saved.frame)
                    }
                    speakPhonon()
                }
            }
        }
        if (phononRestoring) return
        if (phononSynthesisGuard.blocked) {
            pauseReading(); publish("No se pudo reproducir Phonon."); return
        }
        if (phononActive == null) {
            if (textOffset in 1 until text.length &&
                Character.isLowSurrogate(text[textOffset]) &&
                Character.isHighSurrogate(text[textOffset - 1])) {
                textOffset--
            }
            while (textOffset < text.length) {
                val end = phononBoundary(textOffset)
                if (!text.substring(textOffset, end).isBlank()) break
                textOffset = end
                persist()
            }
            if (textOffset >= text.length) { pauseReading(); return }
            val failure = phononFailure
            if (failure != null && failure.first == textOffset) { failPhonon(failure.second); return }
            val next = phononReady
            if (next != null && next.start == textOffset) {
                phononReady = null
                startPhononMedia(next, next.resumeFrame)
                if (!playing || phononActive == null) return
            }
        }
        if (phononRenderBusy || phononReady != null || phononFailure != null ||
            SystemClock.elapsedRealtime() < phononRetryAt) return
        val from = phononActive?.end ?: textOffset
        if (from >= text.length) return
        val end = phononBoundary(from)
        val segment = text.substring(from, end)
        if (segment.isBlank()) return // consume only when current
        if (phononModelRevision != NativePhononModelStore.resumeRevision(applicationContext)) {
            failPhonon("No se pudo reproducir Phonon."); return
        }
        val generation = phononGeneration
        val reader = phononReader ?: NativePhononReader(applicationContext).also { phononReader = it }
        if (!phononSynthesisGuard.begin(SystemClock.elapsedRealtime())) return
        phononRenderBusy = true
        reader.renderBuffered(segment, phononVoice, phononLanguage, 1_440_044) { outcome ->
            handler.post {
                val completion = phononSynthesisGuard.finish(SystemClock.elapsedRealtime())
                phononRenderBusy = false
                if (phononDestroyed) return@post
                if (generation == phononGeneration && phononEnabled && completion == ReaderSynthesisWatchdog.Completion.TIMED_OUT) {
                    if (phononTimeoutRetries < 2) {
                        phononTimeoutRetries++
                        phononRetryAt = SystemClock.elapsedRealtime() + phononTimeoutRetries * 1000L
                    } else phononFailure = from to "No se pudo reproducir Phonon."
                } else if (generation == phononGeneration && phononEnabled && completion == ReaderSynthesisWatchdog.Completion.NORMAL) {
                    outcome.fold(onSuccess = { data ->
                        if (phononModelRevision != NativePhononModelStore.resumeRevision(applicationContext)) {
                            phononFailure = from to "No se pudo reproducir Phonon."
                        } else {
                            phononTimeoutRetries = 0
                            phononRetryAt = 0L
                            phononReady = PhononBlock(from, end, data)
                        }
                    }, onFailure = { error ->
                        if (error is ReaderLocalPCM.Failure &&
                            error.reason == ReaderLocalPCM.Reason.OVERSIZED &&
                            phononChunkLimit > 2) {
                            phononChunkLimit = (phononChunkLimit / 2).coerceAtLeast(2)
                        } else {
                            phononFailure = from to ("No se pudo reproducir Phonon: " +
                                error.localizedMessage.orEmpty())
                        }
                    })
                }
                // A stale native return only releases the producer. The
                // current session decides whether it needs a fresh block.
                speakPhonon()
            }
        }
    }

    private fun speakGemini() {
        if (!playing || !geminiEnabled || kind != "text") return
        if(!NativeVoiceCredentials(applicationContext).geminiReady()){
            pauseReading()
            publish("Gemini: comprueba la conexión y escucha una muestra en Motores externos.")
            return
        }
        if (textOffset >= text.length) { pauseReading(); return }
        // Strict 1,200-character request limit; never silently omit text.
        val maximum = (textOffset + 1200).coerceAtMost(text.length)
        val boundary = if (maximum < text.length) {
            (maximum downTo (textOffset + 600).coerceAtMost(maximum))
                .firstOrNull { pos -> pos > textOffset && text[pos - 1].isWhitespace() }
                ?: maximum
        } else maximum
        val fragment = text.substring(textOffset, boundary)
        if (fragment.isBlank()) {
            textOffset = boundary
            persist()
            if (textOffset >= text.length) pauseReading() else speakGemini()
            return
        }
        invalidateGeminiRequest()
        val generation = geminiGeneration
        val request=NativeGeminiRequest()
        geminiRequest=request
        geminiNextOffset = boundary
        player?.release()
        player = null
        NativeTemporaryCache.release(geminiAudioFile)
        geminiAudioFile = null
        val chosen = getSharedPreferences("native-reader-preferences", MODE_PRIVATE)
            .getString("gemini.voice", "Kore") ?: "Kore"
        geminiWorker.execute {
            try {
                val data = NativeGeminiSpeech.generate(applicationContext, fragment, chosen,request)
                handler.post {
                    if (generation != geminiGeneration || !playing || !geminiEnabled) return@post
                    try {
                        val file = NativeTemporaryCache.create(cacheDir,"tiflo-reader-gemini-", ".wav")
                        geminiAudioFile = file
                        file.writeBytes(data)
                        val media = MediaPlayer()
                        media.setAudioAttributes(audioAttributes)
                        media.setDataSource(file.absolutePath)
                        media.setOnCompletionListener {
                            if (generation != geminiGeneration || !playing) return@setOnCompletionListener
                            textOffset = geminiNextOffset
                            persist()
                            if (textOffset >= text.length) pauseReading()
                            else speakGemini()
                        }
                        media.prepare()
                        player = media
                        media.start()
                        publish()
                    } catch (_: Exception) {
                        publish("No se pudo reproducir la voz Gemini.")
                        pauseReading()
                    }
                }
            } catch (e: Exception) {
                handler.post {
                    if (generation == geminiGeneration && geminiEnabled && playing) {
                        pauseReading()
                        publish(NativeReaderGeminiStrings.failure("es",e))
                    }
                }
            }
        }
    }

    private fun pauseReading(releaseFocus: Boolean = true, markPause: Boolean = false) {
        val savePause = playing && markPause && getSharedPreferences("native-reader-preferences", MODE_PRIVATE).getBoolean("pause.bookmark",false)
        if (releaseFocus) {
            focusRecovery.cancel()
            NativePlaybackOwner.arbiter.release(playbackLease)
        }
        clearSystemSpeech()
        if (playing) {
            if (kind == "audio") {
                sampleRecordedAudioPosition()
                try { player?.pause() } catch (_: Exception) {}
            } else if (neuralEnabled) {
                // Mark paused first so a native error cannot recurse into pause.
                playing=false
                neuralPlayback.pause()
            } else if (phononEnabled) {
                // Keep the active WAV at its current position; an outstanding
                // render can fill one reserve block but cannot restart playback.
                samplePhononFrame()
                phononPlaybackGuard.clear()
                if (phononMediaReady) try { phononMedia?.pause() }
                catch (_: Exception) { releasePhononMedia() }
            } else if (geminiEnabled) {
                // Cancel unfinished network generation, but keep the current
                // generation when a prepared MediaPlayer must resume later.
                if (player == null) invalidateGeminiRequest()
                else try { player?.pause() } catch (_: Exception) {
                    invalidateGeminiRequest()
                    player?.release()
                    player = null
                }
            } else {
                tts?.stop()
            }
        }
        // A late TTS callback must never start another segment after pause/stop.
        playing = false
        releasePlaybackWakeLock()
        handler.removeCallbacks(ticker)
        persist(markPause=savePause)
        publish()
        stopForegroundIfIdle()
        if (releaseFocus && focused) {
            focusRequest?.let { manager?.abandonAudioFocusRequest(it) }
            focused = false
            focusRequest = null
        }
    }

    private fun stopReading() {
        focusRecovery.cancel()
        handler.removeCallbacks(sleepExpiration)
        sleepDeadlineMs = 0L
        pauseReading()
        if(neuralEnabled)neuralPlayback.stop()
        neuralEnabled=false
        invalidateGeminiRequest()
        resetPhononBuffer()
        player?.release()
        player = null
        NativeTemporaryCache.release(geminiAudioFile)
        geminiAudioFile = null
        tts?.stop()
        book = null
        kind = ""
        snapshot.value = NativePlaybackSnapshot()
        session?.setPlaybackState(PlaybackState.Builder()
            .setState(PlaybackState.STATE_STOPPED, 0, 0f).build())
        stopForegroundIfIdle()
        stopSelf()
    }

    private fun seekTo(requested: Int) {
        if (kind == "audio") {
            val segment = segments.getOrNull(segmentIndex)
            val minTime = segment?.startMs?.coerceAtLeast(0) ?: 0
            val maxTime = segment?.endMs?.takeIf { it > minTime }
                ?.coerceAtMost(durationMs) ?: durationMs
            positionMs = requested.coerceIn(minTime, maxTime)
            player?.seekTo(positionMs)
        } else if (kind == "text") {
            val max = text.length
            textOffset = requested.coerceIn(0, max)
            if(neuralEnabled)neuralPlayback.stop()
            if (phononEnabled) {
                resetPhononBuffer(discardCheckpoint = true)
            }
            if (playing) speakCurrent()
        }
        persist()
        publish()
    }

    private fun nextSegment() {
        if (kind == "audio" && segmentIndex < segments.lastIndex) {
            openSegment(segmentIndex + 1)
        } else if (kind == "text") {
            val index = ReaderUnits.indexForOffset(units, textOffset)
            textOffset = units.getOrNull(index + 1)?.start ?: text.length
            if(neuralEnabled)neuralPlayback.stop()
            if (phononEnabled) {
                resetPhononBuffer(discardCheckpoint = true)
            }
            if (playing) speakCurrent()
            persist()
        } else pauseReading()
    }

    private fun previousSegment() {
        if (kind == "audio" && segmentIndex > 0) {
            openSegment(segmentIndex - 1)
        } else if (kind == "text") {
            val index = ReaderUnits.indexForOffset(units, textOffset)
            textOffset = units.getOrNull(index - 1)?.start ?: 0
            if(neuralEnabled)neuralPlayback.stop()
            if (phononEnabled) {
                resetPhononBuffer(discardCheckpoint = true)
            }
            if (playing) speakCurrent()
            persist()
        }
    }

    private fun bookmark(requestedBookId: String) {
        val current = book ?: return
        if (current.id != requestedBookId) return
        val result = try {
            if (kind == "audio") {
                sampleRecordedAudioPosition()
                store.saveExplicitBookmark(current.id, audioMark = ReaderAudioMark(segmentIndex, positionMs))
            } else store.saveExplicitBookmark(current.id, textMark = textOffset)
        } catch (_: Exception) {
            ReaderBookmarkWrite(null, NativeReaderFeedback.Outcome.ERROR)
        }
        result.book?.let { book = it }
        publish()
        bookmarkConfirmations.tryEmit(ReaderBookmarkConfirmation(current.id, kind, result.outcome))
    }

    private fun savePhononCheckpoint() {
        val identity = phononCheckpointIdentity ?: return
        val block = phononActive ?: return
        if (textOffset != block.start ||
            phononModelRevision != NativePhononModelStore.resumeRevision(applicationContext)) return
        samplePhononFrame()
        ReaderPhononCheckpoint.create(identity, block.start, block.end, phononFrame, block.data)?.let {
            ReaderPhononCheckpointStore.save(applicationContext, it)
        }
    }

    private fun persist(markPause:Boolean=false) {
        val current = book ?: return
        try {
            // Fetch + modify + save under one metadata lock. Do not replace
            // a recently renamed title, queue status, folder or favorite.
            val updated = store.changeBook(current.id) { latest ->
                val now = if (playing) System.currentTimeMillis() else latest.lastReadAt
                if (kind == "audio") latest.copy(
                    trackIndex = segmentIndex, audioPositionMs = positionMs,
                    lastReadAt = now,
                    pausedAudioMark = if(markPause) ReaderAudioMark(segmentIndex,positionMs) else latest.pausedAudioMark
                ) else latest.copy(offset = textOffset, lastReadAt = now,
                    pausedTextOffset = if(markPause) textOffset else latest.pausedTextOffset)
            } ?: return
            book = updated
            lastProgressWriteMs = android.os.SystemClock.elapsedRealtime()
            if (kind == "text" && phononEnabled) savePhononCheckpoint()
        } catch (e: Exception) {
            publish("No se pudo guardar la posición: " + e.message.orEmpty())
        }
    }

    private fun publish(error: String = "") {
        val current = book ?: return
        snapshot.value = NativePlaybackSnapshot(
            bookId = current.id, title = current.title, kind = kind, playing = playing,
            segment = segmentIndex, segmentCount = segments.size,
            positionMs = positionMs, durationMs = durationMs,
            textOffset = textOffset, textLength = text.length, error = error,
            sleepMinutes = ((remainingSleepMs() + 59999L) / 60000L).toInt(),
            audioMarks = current.audioMarks.ifEmpty {
                current.marks.map { ReaderAudioMark(current.trackIndex, it) }
            },
            textMarks = current.marks,
            pausedTextOffset=current.pausedTextOffset,
            pausedAudioMark=current.pausedAudioMark,
            synchronizedText = if (kind == "audio") {
                segments.getOrNull(segmentIndex)?.synchronizedText.orEmpty()
            } else ""
        )
        session?.setMetadata(android.media.MediaMetadata.Builder()
            .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, current.title)
            .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, "TifloLector")
            .build())
        val state = if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        val supported = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND
        session?.setPlaybackState(PlaybackState.Builder()
            .setActions(supported).setState(state,
                (if (kind == "audio") positionMs else textOffset).toLong(),
                if (playing) {
                    if (kind == "text" && !geminiEnabled && !phononEnabled && !neuralEnabled) systemSpeakingRate else speed
                } else 0f).build())
        if (foreground || playing) showNotification(startForegroundNow = false)
    }

    private fun intentFor(action: String, request: Int): PendingIntent =
        PendingIntent.getService(this, request,
            Intent(this, NativeReaderPlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun showNotification(startForegroundNow: Boolean) {
        val launch = PendingIntent.getActivity(this, 90,
            Intent(this, NativePrototypeActivity::class.java)
                .putExtra("tiflolector-open-book", book?.id.orEmpty())
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val details = (book?.title ?: "TifloLector")
        val prev = Notification.Action.Builder(
            android.R.drawable.ic_media_previous, "Anterior", intentFor(ACTION_PREVIOUS, 1)).build()
        val toggle = Notification.Action.Builder(
            if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (playing) "Pausar" else "Reproducir",
            intentFor(ACTION_TOGGLE, 2)).build()
        val next = Notification.Action.Builder(
            android.R.drawable.ic_media_next, "Siguiente", intentFor(ACTION_NEXT, 3)).build()
        val note = Notification.Builder(this, "tiflolector-playback")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(details).setContentText(
                if (playing) "Reproduciendo" else "Pausado"
            ).setContentIntent(launch)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setStyle(Notification.MediaStyle()
                .setMediaSession(session?.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .addAction(prev).addAction(toggle).addAction(next)
            .setOngoing(playing)
            .build()
        if (startForegroundNow || playing) {
            if (Build.VERSION.SDK_INT >= 29)
                startForeground(4707, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            else startForeground(4707, note)
            foreground = true
        } else (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .notify(4707, note)
    }

    private fun stopForegroundIfIdle() {
        if (!playing && foreground && !focusRecovery.resumeOnGain) {
            stopForeground(STOP_FOREGROUND_DETACH)
            foreground = false
        }
        if (book == null) (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .cancel(4707)
    }

    override fun onDestroy() {
        // Read the current player before releasing it, not the last UI tick.
        if (playing) sampleRecordedAudioPosition()
        if(neuralEnabled)neuralPlayback.stop()
        NativePlaybackOwner.arbiter.release(playbackLease)
        focusRecovery.cancel()
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(sleepExpiration)
        releasePlaybackWakeLock()
        persist()
        playing = false
        clearSystemSpeech()
        invalidateGeminiRequest()
        player?.release()
        NativeTemporaryCache.release(geminiAudioFile)
        geminiWorker.shutdownNow()
        phononDestroyed = true
        handler.removeCallbacks(phononMonitor)
        phononMonitorScheduled = false
        resetPhononBuffer()
        phononReader?.close()
        phononReader = null
        tts?.stop()
        tts?.shutdown()
        if (focused) focusRequest?.let { manager?.abandonAudioFocusRequest(it) }
        try { unregisterReceiver(becomingNoisy) } catch (_: Exception) {}
        session?.release()
        session = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

package com.tifloacosta.nativeprototype

import android.app.*
import android.content.*
import android.media.*
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.*
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.security.MessageDigest
import android.net.Uri
import android.media.audiofx.Equalizer
import kotlinx.coroutines.*

internal data class NativeStreamState(
    val title: String = "", val url: String = "", val playing: Boolean = false,
    val preparing: Boolean = false, val position: Int = 0, val duration: Int = 0,
    val failed: Boolean = false, val musicId: String = "", val queueIndex: Int = 0,
    val queueSize: Int = 0, val shuffle: Boolean = false, val repeat: NativeMusicRepeat = NativeMusicRepeat.OFF,
    val musicAlbum: String = "", val musicArtist: String = "", val playlistId: String = "", val eqAvailable: Boolean = false, val onlineMusic: Boolean = false, val cinema: Boolean = false, val videoWidth: Int = 0, val videoHeight: Int = 0, val podcast: Boolean = false,
    val videoTracks: List<NativeVideoTrack> = emptyList(), val trackIndex: Int = -1,
    val cueText: String = "", val driveFailure: NativeCinemaDrive.Failure? = null,
    val cinemaSession: String = ""
)

/** Stream playback lives outside Compose. Explicit play is required after process death. */
class NativeStreamPlaybackService : Service() {
    companion object {
        internal val state = MutableStateFlow(NativeStreamState())
        private var activeService: NativeStreamPlaybackService? = null
        internal fun attachCinemaSurface(surface: android.view.Surface) {
            activeService?.attachSurface(surface)
        }
        internal fun detachCinemaSurface(surface: android.view.Surface) {
            activeService?.detachSurface(surface)
        }
        private const val CHANNEL = "tiflo-stream-playback"
        private const val NOTIFICATION = 4708
        private const val START = "stream.START"
        private const val TOGGLE = "stream.TOGGLE"
        private const val PAUSE = "stream.PAUSE"
        private const val PLAY = "stream.PLAY"
        private const val SEEK = "stream.SEEK"
        private const val CINEMA_SEEK = "stream.CINEMA_SEEK"
        private const val CINEMA_JUMP = "stream.CINEMA_JUMP"
        private const val MUSIC_JUMP = "stream.MUSIC_JUMP"
        private const val MUSIC_SLEEP = "stream.MUSIC_SLEEP"
        internal val musicSleepDeadline = MutableStateFlow(0L)

        internal fun jumpMusic(context: Context, forward: Boolean) =
            send(context, MUSIC_JUMP, if (forward) 1 else -1)

        internal fun setMusicSleep(context: Context, minutes: Int) {
            require(minutes in listOf(0, 15, 30))
            send(context, MUSIC_SLEEP, minutes)
        }

        private const val PODCAST_SLEEP = "stream.PODCAST_SLEEP"
        internal val podcastSleepOptions = listOf(5, 10, 15, 30, 45, 60)
        internal val podcastSleepDeadline = MutableStateFlow(0L)

        internal fun setPodcastSleep(context: Context, minutes: Int) {
            require(minutes == 0 || minutes in podcastSleepOptions)
            send(context, PODCAST_SLEEP, minutes)
        }

        private const val PODCAST_MARKER = "stream.PODCAST_MARKER"

        internal fun seekPodcastMarker(context: Context, url: String, position: Int) {
            if (state.value.podcast && state.value.url == url) {
                context.startService(Intent(context, NativeStreamPlaybackService::class.java)
                    .setAction(PODCAST_MARKER).putExtra("url", url).putExtra("position", position))
            }
        }

        private const val PODCAST_JUMP = "stream.PODCAST_JUMP"
        internal val podcastJumpOptions = listOf(10, 15, 30, 45, 60)

        private fun podcastJumpKey(forward: Boolean) =
            if (forward) "podcast-jump-forward" else "podcast-jump-back"

        internal fun podcastJumpSeconds(context: Context, forward: Boolean): Int =
            context.getSharedPreferences("native-stream-positions", Context.MODE_PRIVATE)
                .getInt(podcastJumpKey(forward), 30).takeIf { it in podcastJumpOptions } ?: 30

        internal fun setPodcastJumpSeconds(context: Context, forward: Boolean, seconds: Int) {
            require(seconds in podcastJumpOptions)
            context.getSharedPreferences("native-stream-positions", Context.MODE_PRIVATE)
                .edit().putInt(podcastJumpKey(forward), seconds).apply()
        }

        internal fun jumpPodcast(context: Context, forward: Boolean) =
            send(context, PODCAST_JUMP, if (forward) 1 else -1)

        private const val PODCAST_SPEED = "stream.PODCAST_SPEED"
        internal val podcastSpeeds = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
        private const val PODCAST_SPEED_KEY = "podcast-playback-speed"

        internal fun podcastSpeed(context: Context): Float =
            context.getSharedPreferences("native-stream-positions", Context.MODE_PRIVATE)
                .getFloat(PODCAST_SPEED_KEY, 1f).takeIf { it in podcastSpeeds } ?: 1f

        internal fun selectPodcastSpeed(context: Context, speed: Float) {
            require(speed in podcastSpeeds)
            context.getSharedPreferences("native-stream-positions", Context.MODE_PRIVATE)
                .edit().putFloat(PODCAST_SPEED_KEY, speed).apply()
            if (state.value.playing) send(context, PODCAST_SPEED)
        }
        private const val STOP = "stream.STOP"
        private const val MUSIC = "stream.MUSIC"
        private const val CINEMA = "stream.CINEMA"
        internal fun startPublicCinema(context: Context,title:String,url:String) =
            startCinemaParts(context,listOf(title to url),0)
        private data class CinemaRequest(val token: String, val parts: List<Pair<String,String>>, val index: Int, val account: Pair<String,String>?, val drive: DriveRequest? = null, val local: Uri? = null) { override fun toString() = "Cinema request" }
        private data class DriveRequest(val config: NativeCinemaDrive.Config, val hit: NativeCinemaHit, val root: String) {
            override fun toString() = "Cinema Drive request"
        }
        internal fun startDriveCinema(context: Context, config: NativeCinemaDrive.Config, hit: NativeCinemaHit, root: String) {
            require(NativeCinemaDrive.validId(hit.id) && hit.folderIds.firstOrNull() == root)
            val pending = CinemaRequest(java.util.UUID.randomUUID().toString(),listOf(hit.name to "drive-cinema:"+hit.source+":"+hit.id),0,null,DriveRequest(config,hit,root))
            cinemaRequest.set(pending)
            try { ContextCompat.startForegroundService(context, Intent(context, NativeStreamPlaybackService::class.java).setAction(CINEMA).putExtra("request",pending.token)) }
            catch(e: Exception) { cinemaRequest.compareAndSet(pending,null); throw e }
        }
        private val cinemaRequest = java.util.concurrent.atomic.AtomicReference<CinemaRequest?>(null)
        internal fun startCinema(context: Context, title: String, url: String, user: String, password: String) =
            startCinemaParts(context,listOf(title to url),0,user to password)
        internal fun startLocalVideo(context: Context, title: String, uri: Uri) {
            require(uri.scheme == "content" && !uri.authority.isNullOrBlank())
            val token = java.util.UUID.randomUUID().toString()
            val pending = CinemaRequest(token, listOf(title to "local-video:$token"), 0, null, local = uri)
            cinemaRequest.set(pending)
            try {
                ContextCompat.startForegroundService(context, Intent(context, NativeStreamPlaybackService::class.java)
                    .setAction(CINEMA).putExtra("request", token))
            } catch (e: Exception) { cinemaRequest.compareAndSet(pending, null); throw e }
        }
        /** SAF-selected file: Android's provider controls whether bytes are
         * served on demand or fetched locally. The app does not import it. */
        internal fun startPersonalDocumentCinema(context: Context, title:String, uri:Uri) {
            require(uri.scheme=="content" && !uri.authority.isNullOrBlank())
            val digest=MessageDigest.getInstance("SHA-256").digest(uri.toString().toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
            val token=java.util.UUID.randomUUID().toString()
            val pending=CinemaRequest(token,listOf(title.take(250) to "personal-document:$digest"),0,null,local=uri)
            cinemaRequest.set(pending)
            try{ContextCompat.startForegroundService(context,Intent(context,NativeStreamPlaybackService::class.java).setAction(CINEMA).putExtra("request",token))}
            catch(e:Exception){cinemaRequest.compareAndSet(pending,null);throw e}
        }
        internal fun startPersonalCinema(context: Context, id: String) {
            val item = NativeCinemaPersonal.snapshot(context).items.firstOrNull { it.id==id } ?: error("missing personal item")
            val file = NativeCinemaPersonal.file(context,item) ?: error("missing personal file")
            val token = java.util.UUID.randomUUID().toString()
            val pending = CinemaRequest(token,listOf(item.title to "personal-cinema:$id"),0,null,local=Uri.fromFile(file))
            cinemaRequest.set(pending)
            try { ContextCompat.startForegroundService(context, Intent(context,NativeStreamPlaybackService::class.java).setAction(CINEMA).putExtra("request",token)) }
            catch(e:Exception){cinemaRequest.compareAndSet(pending,null);throw e}
        }
        internal fun selectVideoTrack(key: String, index: Int): Boolean =
            activeService?.changeTrack(key, index) == true

        internal fun startCinemaParts(context: Context, parts: List<Pair<String,String>>, index: Int, account: Pair<String,String>? = null) {
            require(index in parts.indices)
            val snapshot = parts.toList()
            require(snapshot.all { (_,url) ->
                if (account != null) NativeAudiocinemateca.mediaUrl(url) == url
                else runCatching { java.net.URI(url).let { it.scheme=="https" && !it.host.isNullOrBlank() && it.userInfo==null && it.port==-1 && it.fragment==null } }.getOrDefault(false)
            })
            val pending = CinemaRequest(java.util.UUID.randomUUID().toString(),snapshot,index,account)
            cinemaRequest.set(pending)
            try { ContextCompat.startForegroundService(context, Intent(context, NativeStreamPlaybackService::class.java).setAction(CINEMA).putExtra("request",pending.token)) }
            catch(e: Exception) { cinemaRequest.compareAndSet(pending,null); throw e }
        }
        private const val NEXT = "stream.NEXT"
        private const val PREVIOUS = "stream.PREVIOUS"
        private const val SHUFFLE = "stream.SHUFFLE"
        private const val REPEAT = "stream.REPEAT"
        private const val EQ = "stream.EQ"
        internal fun refreshEqualizer(context: Context) = send(context, EQ)
        internal data class MusicResume(
            val queue: NativeMusicQueue.Snapshot, val position: Int, val title: String, val playlist: String,
            val collection: String = if (playlist.isBlank()) "library" else "playlist:$playlist"
        )
        internal val musicResumeRevision = MutableStateFlow(0)
        internal val musicHistoryRevision = MutableStateFlow(0)
        private const val MUSIC_QUEUE_KEY = "local-music-resume-queue"

        private fun musicCollectionPrefix(collection: String): String = "music-collection-" + NativeCinemaSaved.key(collection) + "-"

        internal fun lastMusic(context: Context, collection: String? = null): MusicResume? {
            val prefs = context.getSharedPreferences("native-stream-positions", Context.MODE_PRIVATE)
            return runCatching {
                val prefix = collection?.let(::musicCollectionPrefix) ?: "local-music-resume-"
                val json = org.json.JSONObject(prefs.getString(prefix + "queue", null) ?: return null)
                val items = json.getJSONArray("ids")
                val order = json.getJSONArray("order")
                val snapshot = NativeMusicQueue.Snapshot(
                    (0 until items.length()).map(items::getString),
                    (0 until order.length()).map(order::getInt),
                    json.getInt("cursor"), json.optBoolean("shuffle"),
                    NativeMusicRepeat.valueOf(json.optString("repeat", "OFF"))
                )
                if (snapshot.current == null) null else MusicResume(snapshot,
                    prefs.getInt(prefix + "position", 0).coerceAtLeast(0),
                    prefs.getString(prefix + "title", "").orEmpty(),
                    prefs.getString(prefix + "playlist", "").orEmpty(),
                    collection ?: prefs.getString(prefix + "collection", null)
                        ?: prefs.getString(prefix + "playlist", "").orEmpty().let { if(it.isBlank()) "library" else "playlist:$it" })
            }.getOrNull()
        }

        internal fun resumeMusic(context: Context, collection: String? = null, available: List<String>? = null) {
            var resume = lastMusic(context, collection) ?: return
            if (available != null) {
                val counts = available.groupingBy { it }.eachCount()
                // If duplicate occurrences changed, the old occurrence identity is
                // ambiguous. Do not silently resume an incorrect occurrence.
                if (resume.queue.ids.groupingBy { it }.eachCount().any { (id,count) ->
                        (counts[id] ?: 0) in 1 until count }) return
                val restored = NativeMusicQueue()
                if (!restored.restore(resume.queue,available.toSet())) return
                resume = resume.copy(queue=restored.snapshot())
            }
            val index = resume.queue.order.getOrNull(resume.queue.cursor) ?: return
            startMusic(context, resume.queue.ids, index, resume.playlist, resume)
        }

        private data class MusicRequest(
            val token: String, val ids: List<String>, val index: Int, val playlist: String,
            val resume: MusicResume?, val collection: String
        )
        private val request = java.util.concurrent.atomic.AtomicReference<MusicRequest?>(null)
        internal fun startMusic(context: Context, ids: List<String>, index: Int, playlistId: String = "", resume: MusicResume? = null,
                                collection: String = resume?.collection ?: if (playlistId.isBlank()) "library" else "playlist:$playlistId") {
            if (ids.isEmpty() || index !in ids.indices) return
            val pending = MusicRequest(java.util.UUID.randomUUID().toString(), ids.toList(), index, playlistId, resume, collection)
            request.set(pending)
            try {
                ContextCompat.startForegroundService(context, Intent(context, NativeStreamPlaybackService::class.java)
                    .setAction(MUSIC).putExtra("request", pending.token))
            } catch (e: Exception) {
                request.compareAndSet(pending, null)
                throw e
            }
        }
        internal fun next(context: Context) = send(context, NEXT)
        internal fun previous(context: Context) = send(context, PREVIOUS)
        internal fun shuffle(context: Context) = send(context, SHUFFLE)
        internal fun repeat(context: Context) = send(context, REPEAT)

        internal data class PodcastResume(val episode: NativeEpisode, val queued: Boolean)
        internal val podcastResumeRevision = kotlinx.coroutines.flow.MutableStateFlow(0)

        internal fun lastPodcast(context: Context): PodcastResume? {
            val prefs = context.getSharedPreferences("native-stream-positions", Context.MODE_PRIVATE)
            val url = prefs.getString("podcast-resume-url", null) ?: return null
            if (!MediaLogic.validWebUrl(url)) return null
            val title = prefs.getString("podcast-resume-title", null) ?: return null
            return PodcastResume(NativeEpisode(title, url), prefs.getBoolean("podcast-resume-queued", false))
        }

        private const val PODCAST_CONTINUOUS_KEY = "podcast-continuous-playback"
        internal fun podcastContinuous(context: Context): Boolean =
            context.getSharedPreferences("native-stream-positions", Context.MODE_PRIVATE).getBoolean(PODCAST_CONTINUOUS_KEY,false)
        internal fun setPodcastContinuous(context: Context, enabled: Boolean) {
            context.getSharedPreferences("native-stream-positions", Context.MODE_PRIVATE)
                .edit().putBoolean(PODCAST_CONTINUOUS_KEY,enabled).apply()
        }
        internal fun podcastPosition(context: Context,url: String): Int =
            context.getSharedPreferences("native-stream-positions", Context.MODE_PRIVATE)
                .getInt(NativeCinemaSaved.key(url),0).coerceAtLeast(0)

        internal fun forgetPodcastPosition(context: Context,url: String): Boolean {
            if(state.value.podcast && state.value.url == url) return false
            val prefs = context.getSharedPreferences("native-stream-positions",Context.MODE_PRIVATE)
            val edit = prefs.edit().remove(NativeCinemaSaved.key(url))
            if(lastPodcast(context)?.episode?.url == url)
                edit.remove("podcast-resume-url").remove("podcast-resume-title").remove("podcast-resume-queued")
            val ok = edit.commit()
            if(ok) podcastResumeRevision.value++
            return ok
        }

        private data class PodcastCollectionRequest(val token: String,val episodes: List<NativeEpisode>)
        private val podcastCollectionRequest = java.util.concurrent.atomic.AtomicReference<PodcastCollectionRequest?>(null)
        internal fun start(
            context: Context, episode: NativeEpisode, onlineMusic: Boolean = false,
            podcastQueue: Boolean = false, podcast: Boolean = false,
            podcastUpcoming: List<NativeEpisode> = emptyList(),
            podcastLocalOnly: Boolean = false
        ) {
            require(!podcastLocalOnly || (podcast && !podcastQueue && !onlineMusic && podcastUpcoming.isEmpty()))
            if (!MediaLogic.validWebUrl(episode.url)) return
            val forthcoming = if(podcast && !podcastQueue && podcastContinuous(context))
                podcastUpcoming.filter { it.url != episode.url && MediaLogic.validWebUrl(it.url) }.distinctBy { it.url }.take(100)
                else emptyList()
            val request = forthcoming.takeIf { it.isNotEmpty() }?.let {
                PodcastCollectionRequest(java.util.UUID.randomUUID().toString(),it)
            }
            podcastCollectionRequest.set(request)
            try {
                ContextCompat.startForegroundService(context, Intent(context, NativeStreamPlaybackService::class.java)
                    .setAction(START).putExtra("title", episode.title).putExtra("url", episode.url)
                    .putExtra("onlineMusic", onlineMusic).putExtra("podcastQueue", podcastQueue).putExtra("podcast", podcast)
                    .putExtra("podcastLocalOnly", podcastLocalOnly)
                    .putExtra("podcastCollectionToken",request?.token))
            } catch(e: Exception) {
                if(request != null) podcastCollectionRequest.compareAndSet(request,null)
                throw e
            }
        }
        internal fun toggle(context: Context) = send(context, TOGGLE)
        internal fun seek(context: Context, position: Int) = send(context, SEEK, position)
        internal fun seekCinema(context: Context, session: String, position: Int) =
            sendCinemaCommand(context, session, CINEMA_SEEK, position)
        internal fun jumpCinema(context: Context, session: String, forward: Boolean) =
            sendCinemaCommand(context, session, CINEMA_JUMP, if (forward) 1 else -1)
        private fun sendCinemaCommand(context: Context, session: String, action: String, position: Int) {
            val current = state.value
            if (session.isBlank() || !current.cinema || current.cinemaSession != session) return
            context.startService(Intent(context, NativeStreamPlaybackService::class.java)
                .setAction(action).putExtra("cinemaSession", session).putExtra("position", position))
        }
        internal fun stop(context: Context) = send(context, STOP)
        internal fun stopCinema(context: Context) {
            cinemaRequest.set(null)
            if (state.value.cinema) send(context, STOP)
        }
        private fun send(context: Context, action: String, position: Int = 0) {
            if (state.value.url.isNotBlank() || state.value.musicId.isNotBlank()) context.startService(Intent(context, NativeStreamPlaybackService::class.java)
                .setAction(action).putExtra("position", position))
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val musicSleepTask = Runnable { expireMusicSleep() }

    private fun cancelMusicSleep() {
        handler.removeCallbacks(musicSleepTask)
        musicSleepDeadline.value = 0L
    }

    private fun scheduleMusicSleep(minutes: Int) {
        cancelMusicSleep()
        if (minutes !in listOf(15, 30)) return
        val delayMillis = minutes * 60_000L
        musicSleepDeadline.value = SystemClock.elapsedRealtime() + delayMillis
        handler.postDelayed(musicSleepTask, delayMillis)
    }

    // Handler delays use uptime. Check elapsed time on every playback entry
    // and tick as well, so sleeping or focus loss cannot extend the timer.
    private fun expireMusicSleep(): Boolean {
        val deadline = musicSleepDeadline.value
        if (state.value.musicId.isBlank() || deadline == 0L ||
            SystemClock.elapsedRealtime() < deadline) return false
        cancelMusicSleep()
        pause()
        return true
    }

    private val podcastSleepTask = Runnable {
        cancelPodcastSleep()
        if (playingPodcast) pause()
    }

    private fun cancelPodcastSleep() {
        handler.removeCallbacks(podcastSleepTask)
        podcastSleepDeadline.value = 0L
    }

    private fun schedulePodcastSleep(minutes: Int) {
        cancelPodcastSleep()
        if (minutes !in podcastSleepOptions) return
        val delayMillis = minutes * 60_000L
        podcastSleepDeadline.value = SystemClock.elapsedRealtime() + delayMillis
        handler.postDelayed(podcastSleepTask, delayMillis)
    }
    private val prefs by lazy { getSharedPreferences("native-stream-positions", MODE_PRIVATE) }
    private val audio by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private val attributes: AudioAttributes get() = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(if (state.value.musicId.isNotBlank() || state.value.onlineMusic) AudioAttributes.CONTENT_TYPE_MUSIC else AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val musicQueue = NativeMusicQueue()
    private var persistedMusicQueue: NativeMusicQueue.Snapshot? = null
    private var persistedMusicTitle: String? = null
    private var persistedMusicCollection: String? = null
    private var musicCollection = "library"
    private var musicTracks = emptyMap<String, NativeMusicTrack>()
    private var playlistId = ""
    private var equalizer: Equalizer? = null
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var musicLoad: Job? = null
    private var loadGeneration = 0
    private var recorded = false
    private var player: MediaPlayer? = null
    private var cinemaSurface: android.view.Surface? = null
    private fun attachSurface(surface: android.view.Surface) {
        if (!surface.isValid) return
        cinemaSurface = surface
        if (state.value.cinema) runCatching { player?.setSurface(surface) }
    }
    private fun detachSurface(surface: android.view.Surface) {
        if (cinemaSurface !== surface) return
        if (state.value.cinema) runCatching { player?.setSurface(null) }
        cinemaSurface = null
    }
    private var cinemaAccount: Pair<String,String>? = null
    private var driveRequest: DriveRequest? = null
    private var driveLoad: Job? = null
    private var driveGeneration = 0
    private var driveMedia: NativeCinemaDrive.ValidatedMedia? = null
    private fun cancelDriveLoad() { driveGeneration++; driveLoad?.cancel(); driveLoad=null; driveMedia=null }
    private var localVideo: Uri? = null
    private fun changeTrack(key: String, index: Int): Boolean {
        val source = player ?: return false
        val current = state.value
        if (!prepared || !current.cinema || current.url != key) return false
        if (index >= 0 && current.videoTracks.none { it.index == index }) return false
        if (index == current.trackIndex) return true
        return runCatching {
            if (index < 0) source.deselectTrack(current.trackIndex) else source.selectTrack(index)
            state.value = current.copy(trackIndex = index, cueText = "")
            true
        }.getOrDefault(false)
    }

    private val cinemaSeekQueue = NativeCinemaSeekQueue()
    private var cinemaSeekOrigin = 0
    private val cinemaSeekTimeout = Runnable { if (cinemaSeekQueue.target != null) fail() }
    private var cinemaParts = emptyList<Pair<String,String>>()
    private var cinemaIndex = 0
    private var cinemaSource: NativeCinemaRangeSource? = null
    private var prepared = false
    private var pendingPlay = false
    private var playingPodcastQueue = false
    private var podcastUpcoming = emptyList<NativeEpisode>()
    private var playingPodcast = false
    private var podcastLocalOnly = false
    private var appliedPodcastSpeed = 1f
    private val podcastLibrary by lazy { NativePodcastLibrary(applicationContext) }
    private var focusHeld = false
    private var focusRequest: AudioFocusRequest? = null
    private var focusCallback: AudioManager.OnAudioFocusChangeListener? = null
    private var focusGeneration = 0L
    private val musicFocus = NativeMusicAudioFocusPolicy()
    private var musicPreparationWakeLock: PowerManager.WakeLock? = null
    private fun holdMusicPreparationWakeLock() {
        runCatching {
            val lock = musicPreparationWakeLock ?: getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:MusicPreparation")
                .apply { setReferenceCounted(false) }.also { musicPreparationWakeLock = it }
            lock.acquire(35_000L)
        }
    }

    private fun releaseMusicPreparationWakeLock() {
        runCatching { musicPreparationWakeLock?.let { if (it.isHeld) it.release() } }
        musicPreparationWakeLock = null
    }

    private var musicVolumeDucked = false
    private var musicCompletedWhileWaiting = false
    private var session: MediaSession? = null
    private var lastSave = 0L
    private var foreground = false
    private val preparationTimeout = Runnable { if (state.value.preparing) fail() }
    private val bufferingTimeout = Runnable { if (state.value.playing && !musicFocus.waitingForGain) fail() }
    private val language: String get() = NativeUiText.normalize(getSharedPreferences("native-app-settings-v1", MODE_PRIVATE).getString("language", "").orEmpty())
    private val lease = NativePlaybackArbiter.Lease(NativePlaybackArbiter.Source.PODCAST) { pause() }
    private fun isMusicPlayback(): Boolean = state.value.musicId.isNotBlank() || state.value.onlineMusic

    private fun onAudioFocusChange(change: Int) {
        if (!isMusicPlayback()) {
            // Preserve the established behavior for spoken and cinema content.
            if (change == AudioManager.AUDIOFOCUS_LOSS ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) pause()
            return
        }
        val event = when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> NativeMusicAudioFocusPolicy.Change.LOSS
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> NativeMusicAudioFocusPolicy.Change.TRANSIENT_LOSS
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> NativeMusicAudioFocusPolicy.Change.CAN_DUCK
            AudioManager.AUDIOFOCUS_GAIN -> NativeMusicAudioFocusPolicy.Change.GAIN
            else -> return
        }
        when (musicFocus.change(event, state.value.playing || pendingPlay, NativePlaybackOwner.arbiter.owns(lease))) {
            NativeMusicAudioFocusPolicy.Action.DUCK -> {
                // Older Android and focus requests not handled by system ducking.
                if (prepared && !setMusicDucked(true)) pause()
            }
            NativeMusicAudioFocusPolicy.Action.SUSPEND -> suspendMusicForFocus()
            NativeMusicAudioFocusPolicy.Action.RESTORE_VOLUME -> if (!setMusicDucked(false)) pause()
            NativeMusicAudioFocusPolicy.Action.RESUME -> {
                if (!setMusicDucked(false)) { pause(); return }
                if (musicCompletedWhileWaiting) {
                    musicCompletedWhileWaiting = false
                    moveMusic(true, completed = true)
                } else play()
            }
            NativeMusicAudioFocusPolicy.Action.STOP -> pause()
            NativeMusicAudioFocusPolicy.Action.NONE -> Unit
        }
    }

    private fun setMusicDucked(ducked: Boolean): Boolean {
        if (musicVolumeDucked == ducked) return true
        val current = player ?: return false
        val volume = if (ducked) 0.2f else 1f
        return runCatching { current.setVolume(volume, volume) }.isSuccess.also {
            if (it) musicVolumeDucked = ducked
        }
    }

    private fun suspendMusicForFocus() {
        // Keep the user's playback intent, prepared player, foreground service,
        // queue and audio-focus request. Explicit pause/stop still cancels all.
        if (pendingPlay && !state.value.playing) {
            // The replacement track has not started yet. Keep preparing it,
            // but wait for GAIN before starting or changing its volume.
            updateNotification()
            return
        }
        val current = player
        if (!prepared || current == null) { pause(); return }
        if (runCatching { current.pause() }.isFailure) { fail(); return }
        val duration = state.value.duration
        if (duration > 0) {
            val position = runCatching { current.currentPosition }.getOrDefault(state.value.position).coerceIn(0, duration)
            state.value = state.value.copy(position = position)
            persist()
        }
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(bufferingTimeout)
        updateNotification()
    }
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { pause() }
    }
    private val ticker = object : Runnable {
        override fun run() {
            if (expireMusicSleep()) return
            if (prepared && cinemaSeekQueue.target == null) {
                val position = if (state.value.duration > 0) runCatching { player?.currentPosition ?: state.value.position }.getOrDefault(state.value.position).coerceIn(0, state.value.duration) else 0
                state.value = state.value.copy(position = position)
                if (SystemClock.elapsedRealtime() - lastSave >= 5000) persist()
                updateSession()
            }
            if (state.value.playing) handler.postDelayed(this, if (state.value.cinema && state.value.videoWidth > 0) 200L else 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeService = this
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "TifloAcosta", NotificationManager.IMPORTANCE_LOW))
        }
        ContextCompat.registerReceiver(this, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        session = MediaSession(this, "TifloAcostaPodcast").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { play() }
                override fun onPause() { pause() }
                override fun onStop() { stop() }
                override fun onSeekTo(pos: Long) { seek(pos.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()) }
                override fun onFastForward() { jumpStream(forward = true) }
                override fun onRewind() { jumpStream(forward = false) }
                override fun onSkipToNext() { moveMusic(true) }
                override fun onSkipToPrevious() { moveMusic(false) }
            }, handler)
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            CINEMA -> {
                val pending = cinemaRequest.get()
                if(pending == null || pending.token != intent.getStringExtra("request") || !cinemaRequest.compareAndSet(pending,null)) {
                    if(state.value.url.isBlank() && state.value.musicId.isBlank() && cinemaRequest.get()==null) { showForeground(); stop() }
                    return START_NOT_STICKY
                }
                cancelMusicSleep()
                cancelMusicLoad(); pause(); releasePlayer(); musicQueue.clear(); musicTracks=emptyMap()
                playingPodcastQueue = false
                podcastUpcoming = emptyList()
                playingPodcast = false
                cancelPodcastSleep()
                driveRequest=pending.drive
                cinemaAccount=pending.account
                localVideo = pending.local
                cinemaParts=pending.parts
                cinemaIndex=pending.index
                openCinemaPart(resume=true)
            }
            START -> {
                cinemaRequest.set(null)
                val url = intent.getStringExtra("url").orEmpty()
                val title = intent.getStringExtra("title").orEmpty().take(250)
                if (!MediaLogic.validWebUrl(url)) { stop(); return START_NOT_STICKY }
                cancelMusicSleep()
                cancelMusicLoad()
                pause()
                releasePlayer()
                driveRequest = null
                cinemaAccount = null
                cinemaParts = emptyList()
                musicQueue.clear()
                musicTracks = emptyMap()
                playingPodcastQueue = intent.getBooleanExtra("podcastQueue", false)
                playingPodcast = playingPodcastQueue || intent.getBooleanExtra("podcast", false)
                podcastLocalOnly = playingPodcast && !playingPodcastQueue && intent.getBooleanExtra("podcastLocalOnly", false)
                val request = podcastCollectionRequest.get()
                podcastUpcoming = if(playingPodcast && !playingPodcastQueue && request != null &&
                    request.token == intent.getStringExtra("podcastCollectionToken") &&
                    podcastCollectionRequest.compareAndSet(request,null)) request.episodes else emptyList()
                if (!playingPodcast) cancelPodcastSleep()
                state.value = NativeStreamState(title = title, url = url, preparing = true,
                    position = if (intent.getBooleanExtra("onlineMusic", false)) 0 else prefs.getInt(key(if(intent.getBooleanExtra("publicCinema",false)) "cinema:"+url else url), 0).coerceAtLeast(0),
                    onlineMusic = intent.getBooleanExtra("onlineMusic", false), cinema=intent.getBooleanExtra("publicCinema",false), podcast = playingPodcast,
                    cinemaSession = if (intent.getBooleanExtra("publicCinema",false)) java.util.UUID.randomUUID().toString() else "")
                showForeground()
                prepare()
            }
            MUSIC -> {
                cinemaRequest.set(null)
                val pending = request.get()
                if (pending == null || pending.token != intent.getStringExtra("request") || !request.compareAndSet(pending, null)) {
                    // A newer selection may already be queued; never stop it for a stale command.
                    if (state.value.url.isBlank() && state.value.musicId.isBlank() && request.get() == null) {
                        showForeground()
                        stop()
                    }
                    return START_NOT_STICKY
                }
                val ids = pending.ids
                val index = pending.index
                cancelMusicLoad()
                pause()
                releasePlayer()
                driveRequest = null
                cinemaAccount = null
                cinemaParts = emptyList()
                // The new local selection owns playback during database load.
                // A timer belonging to the former podcast must not pause it.
                playingPodcastQueue = false
                podcastUpcoming = emptyList()
                playingPodcast = false
                cancelPodcastSleep()
                playlistId = pending.playlist
                musicCollection = pending.collection
                musicQueue.clear()
                musicTracks = emptyMap()
                state.value = NativeStreamState(preparing = true, musicId = ids[index], playlistId = playlistId)
                pendingPlay = true
                showForeground()
                NativePlaybackOwner.arbiter.claim(lease)
                val generation = loadGeneration
                musicLoad = ioScope.launch {
                    val result = runCatching { NativeMusicStore(applicationContext).use { it.tracksByIds(ids) } }
                    withContext(Dispatchers.Main) {
                        if (generation != loadGeneration) return@withContext
                        musicLoad = null
                        val map = result.getOrNull()
                        if (map == null || ids[index] !in map) {
                            state.value = state.value.copy(title = NativeMusicText.get(language, "error"))
                            fail(); return@withContext
                        }
                        musicTracks = map
                        val valid = ids.filter { it in map }
                        val start = ids.take(index).count { it in map }
                        val resume = pending.resume
                        if (resume != null && musicQueue.restore(resume.queue, map.keys)) {
                            openMusic(musicQueue.current, resume.position, keepPlaybackLease = true)
                        } else {
                            musicQueue.reset(valid, start)
                            openMusic(musicQueue.current, keepPlaybackLease = true)
                        }
                    }
                }
            }
            EQ -> applyEqualizer()
            NEXT -> moveMusic(true)
            PREVIOUS -> moveMusic(false)
            SHUFFLE -> if (state.value.musicId.isNotBlank()) { musicQueue.setShuffle(!musicQueue.shuffle); syncMusicQueue() }
            REPEAT -> if (state.value.musicId.isNotBlank()) { musicQueue.repeat = NativeMusicRepeat.entries[(musicQueue.repeat.ordinal + 1) % NativeMusicRepeat.entries.size]; syncMusicQueue() }
            TOGGLE -> if (state.value.playing || pendingPlay) pause() else play()
            PLAY -> play()
            PAUSE -> pause()
            SEEK -> seek(intent.getIntExtra("position", 0))
            CINEMA_SEEK -> if (matchesCinemaSession(intent)) seek(intent.getIntExtra("position", 0))
            CINEMA_JUMP -> if (matchesCinemaSession(intent)) jumpStream(intent.getIntExtra("position", 1) > 0)
            MUSIC_JUMP -> if (state.value.musicId.isNotBlank()) jumpStream(intent.getIntExtra("position", 1) > 0)
            MUSIC_SLEEP -> if (state.value.musicId.isNotBlank()) scheduleMusicSleep(intent.getIntExtra("position", 0))
            PODCAST_SLEEP -> if (playingPodcast) schedulePodcastSleep(intent.getIntExtra("position", 0))
            PODCAST_MARKER -> if (playingPodcast && intent.getStringExtra("url") == state.value.url) {
                seek(intent.getIntExtra("position", 0))
            }
            PODCAST_JUMP -> if (playingPodcast) jumpStream(intent.getIntExtra("position", 1) > 0)
            PODCAST_SPEED -> if (playingPodcast && prepared && state.value.playing) {
                applyPodcastSpeed()
                updateNotification()
            }
            STOP -> stop()
            else -> if (state.value.url.isBlank()) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun matchesCinemaSession(intent: Intent): Boolean =
        state.value.cinema && state.value.cinemaSession.isNotBlank() &&
            state.value.cinemaSession == intent.getStringExtra("cinemaSession")

    private fun jumpStream(forward: Boolean) {
        val localMusic = state.value.musicId.isNotBlank()
        val seconds = if (playingPodcast) podcastJumpSeconds(this, forward) else if (localMusic) 15 else 30
        val delta = seconds * 1_000L * if (forward) 1 else -1
        val position = cinemaSeekQueue.target ?: if ((localMusic || state.value.cinema) && prepared)
            runCatching { player?.currentPosition ?: state.value.position }.getOrDefault(state.value.position)
            else state.value.position
        val target = (position + delta).coerceIn(0L, Int.MAX_VALUE.toLong())
        seek(target.toInt())
    }

    private fun cancelMusicLoad() { loadGeneration++; musicLoad?.cancel(); musicLoad = null }

    private fun syncMusicQueue() {
        state.value = state.value.copy(queueIndex = musicQueue.index, queueSize = musicQueue.size,
            shuffle = musicQueue.shuffle, repeat = musicQueue.repeat)
        persist()
        updateNotification()
    }

    private fun openMusic(id: String?, resumePosition: Int = 0, keepPlaybackLease: Boolean = false) {
        val track = musicTracks[id] ?: return
        if (expireMusicSleep()) return
        if (!keepPlaybackLease) pause() else {
            // Already foreground and owner: do not abandon the service or
            // focus in the gap between completed and replacement tracks.
            handler.removeCallbacks(ticker)
            handler.removeCallbacks(preparationTimeout)
            handler.removeCallbacks(bufferingTimeout)
        }
        playingPodcastQueue = false
        podcastUpcoming = emptyList()
        playingPodcast = false
        cancelPodcastSleep()
        holdMusicPreparationWakeLock()
        releasePlayer()
        recorded = false
        state.value = NativeStreamState(title = track.title, url = track.uri, musicId = track.id,
            preparing = true, position = resumePosition, queueIndex = musicQueue.index, queueSize = musicQueue.size,
            shuffle = musicQueue.shuffle, repeat = musicQueue.repeat, playlistId = playlistId,
            musicAlbum = track.album, musicArtist = track.artist)
        pendingPlay = true
        showForeground()
        prepare()
    }

    private fun moveMusic(forward: Boolean, completed: Boolean = false) {
        if (state.value.musicId.isBlank() || musicLoad != null) return
        if (expireMusicSleep()) return
        val retainLease = completed && state.value.playing && focusHeld && NativePlaybackOwner.arbiter.owns(lease)
        val id = if (forward) musicQueue.next(completed) else musicQueue.previous()
        if (id != null) openMusic(id, keepPlaybackLease = retainLease) else if (completed) {
            cancelMusicSleep()
            pause(); releasePlayer()
            state.value = state.value.copy(position = 0, playing = false)
            persist()
            updateNotification()
        }
    }

    private fun openCinemaPart(resume: Boolean) {
        val (title,url) = cinemaParts.getOrNull(cinemaIndex) ?: return
        if (localVideo == null || NativeCinemaPersonalHistory.isReference(url)) NativeCinemaSaved.allow(url)
        state.value = NativeStreamState(title=title.take(250),url=url,preparing=true,cinema=true,
            cinemaSession=java.util.UUID.randomUUID().toString(),
            position=if(resume && url.startsWith("personal-document:")) prefs.getInt(key(url),0).coerceAtLeast(0) else if(resume && NativeCinemaPersonalHistory.isReference(url)) NativeCinemaSaved.resume(this,url,NativeCinemaPersonal.position(this,url.removePrefix("personal-cinema:"))) else if(resume && localVideo == null) NativeCinemaSaved.resume(this,url,prefs.getInt(key("cinema:"+url),0).coerceAtLeast(0)) else 0)
        showForeground()
        if (driveRequest != null) prepareDrive() else prepare()
    }

    private fun prepareDrive() {
        val request = driveRequest ?: return
        cancelDriveLoad()
        val generation = driveGeneration
        handler.removeCallbacks(preparationTimeout)
        handler.postDelayed(preparationTimeout, 90000)
        pendingPlay = true
        NativePlaybackOwner.arbiter.claim(lease)
        driveLoad = ioScope.launch {
            val result = runCatching { NativeCinemaDrive.revalidate(request.config,request.hit,request.root) }
            withContext(Dispatchers.Main) {
                if (generation != driveGeneration || driveRequest !== request) return@withContext
                driveLoad = null
                val media = result.getOrNull()
                if (media == null || !pendingPlay || !NativePlaybackOwner.arbiter.owns(lease)) {
                    fail((result.exceptionOrNull() as? NativeCinemaDrive.HttpFailure)?.kind)
                    return@withContext
                }
                driveMedia = media
                prepare()
            }
        }
    }

    private fun key(url: String): String = MessageDigest.getInstance("SHA-256")
        .digest(url.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun persist() {
        if (state.value.url.startsWith("local-video:")) return
        val current = state.value
        if (current.cinema && cinemaSeekQueue.target != null) return
        if(current.cinema && current.url.startsWith("personal-document:")) {
            if(current.duration>0)prefs.edit().putInt(key(current.url),current.position).apply()
            lastSave=SystemClock.elapsedRealtime()
            return
        }
        if(current.cinema && current.url.startsWith("personal-cinema:")) {
            if(current.duration>0) {
                NativeCinemaPersonal.savePosition(this,current.url.removePrefix("personal-cinema:"),current.position)
                NativeCinemaSaved.record(applicationContext,current.url,current.title,current.position,current.duration,null)
            }
            lastSave=SystemClock.elapsedRealtime()
            return
        }
        if (!current.cinema && current.musicId.isBlank() && !current.onlineMusic && current.url.isNotBlank() && current.duration > 0) {
            val editor = prefs.edit().putInt(key(current.url), current.position)
            val savePodcast = playingPodcast && current.position > 0 && !current.cinema
            val previous = if (savePodcast) lastPodcast(this) else null
            if (savePodcast) {
                editor.putString("podcast-resume-url", current.url)
                    .putString("podcast-resume-title", current.title)
                    .putBoolean("podcast-resume-queued", playingPodcastQueue)
            }
            editor.apply()
            if (savePodcast && (previous?.episode?.url != current.url ||
                    previous?.episode?.title != current.title || previous?.queued != playingPodcastQueue)) {
                podcastResumeRevision.value++
            }
        }
        if (current.musicId.isNotBlank() && current.duration > 0) persistMusic(current)
        if(current.cinema && current.duration>0) NativeCinemaSaved.record(applicationContext,current.url,current.title,current.position,current.duration,driveRequest?.hit)
        lastSave = SystemClock.elapsedRealtime()
    }

    private fun persistMusic(current: NativeStreamState) {
        val snapshot = musicQueue.snapshot()
        if (snapshot.current != current.musicId) return
        val previous = persistedMusicQueue
        val prefix = musicCollectionPrefix(musicCollection)
        val editor = prefs.edit().putInt("local-music-resume-position", current.position)
            .putString("local-music-resume-title", current.title)
            .putString("local-music-resume-playlist", playlistId)
            .putString("local-music-resume-collection", musicCollection)
            .putInt(prefix + "position", current.position)
            .putString(prefix + "title", current.title)
            .putString(prefix + "playlist", playlistId)
        if (snapshot != previous || persistedMusicCollection != musicCollection) {
            val queue = org.json.JSONObject().put("ids", org.json.JSONArray(snapshot.ids))
                .put("order", org.json.JSONArray(snapshot.order)).put("cursor", snapshot.cursor)
                .put("shuffle", snapshot.shuffle).put("repeat", snapshot.repeat.name)
            editor.putString(MUSIC_QUEUE_KEY, queue.toString())
                .putString(prefix + "queue", queue.toString())
        }
        editor.apply()
        if (previous?.current != snapshot.current || persistedMusicTitle != current.title || persistedMusicCollection != musicCollection) musicResumeRevision.value++
        persistedMusicCollection = musicCollection
        persistedMusicQueue = snapshot
        persistedMusicTitle = current.title
    }

    private fun clearCompletedPodcast(url: String) {
        val edit = prefs.edit().remove(key(url))
        if (lastPodcast(this)?.episode?.url == url) edit.remove("podcast-resume-url")
            .remove("podcast-resume-title").remove("podcast-resume-queued")
        edit.apply()
        podcastResumeRevision.value++
    }

    private fun acquireFocus(): Boolean {
        if (focusHeld) return true
        val generation = ++focusGeneration
        val listener = AudioManager.OnAudioFocusChangeListener { change ->
            handler.post {
                // Ignore callbacks queued for abandoned requests or old tracks.
                if (focusHeld && generation == focusGeneration) onAudioFocusChange(change)
            }
        }
        focusCallback = listener
        val result = if (Build.VERSION.SDK_INT >= 26) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes).setWillPauseWhenDucked(!isMusicPlayback())
                .setOnAudioFocusChangeListener(listener, handler).build()
            focusRequest = request
            audio.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audio.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        focusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return focusHeld
    }

    private fun abandonFocus() {
        // Cancel before releasing so late GAIN cannot restart a paused track.
        focusGeneration++
        musicFocus.cancel()
        musicCompletedWhileWaiting = false
        setMusicDucked(false)
        if (focusHeld) {
            if (Build.VERSION.SDK_INT >= 26) focusRequest?.let { audio.abandonAudioFocusRequest(it) }
            else {
                @Suppress("DEPRECATION")
                focusCallback?.let { audio.abandonAudioFocus(it) }
            }
        }
        focusHeld = false
        focusRequest = null
        focusCallback = null
    }

    private fun prepare() {
        val url = state.value.url
        if (url.isBlank()) return
        pendingPlay = true
        if (state.value.musicId.isNotBlank()) holdMusicPreparationWakeLock()
        handler.removeCallbacks(preparationTimeout)
        handler.postDelayed(preparationTimeout, 30000)
        NativePlaybackOwner.arbiter.claim(lease)
        val candidate = MediaPlayer()
        player = candidate
        try {
            candidate.setAudioAttributes(attributes)
            candidate.setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
            if (state.value.cinema && url.startsWith("personal-cinema:")) {
                val item=NativeCinemaPersonal.snapshot(this).items.firstOrNull{it.id==url.removePrefix("personal-cinema:")} ?: error("missing personal item")
                val file=NativeCinemaPersonal.file(this,item) ?: error("missing personal file")
                require(Uri.fromFile(file)==localVideo)
                candidate.setDataSource(file.absolutePath)
            } else if (state.value.cinema && (url.startsWith("local-video:")||url.startsWith("personal-document:"))) {
                candidate.setDataSource(applicationContext, requireNotNull(localVideo))
            } else if (state.value.cinema && driveRequest != null) {
                val request = driveRequest ?: error("No Drive request")
                val media = driveMedia ?: error("Drive media not validated")
                val source = NativeCinemaRangeSource(request.config,request.hit.id,media)
                cinemaSource=source
                candidate.setDataSource(source)
            } else if (state.value.cinema && cinemaAccount != null) {
                val account=cinemaAccount ?: error("No cinema session")
                val source=NativeCinemaRangeSource(url,account.first,account.second)
                cinemaSource=source
                candidate.setDataSource(source)
            } else if (state.value.musicId.isNotBlank()) candidate.setDataSource(applicationContext, Uri.parse(url))
            else {
                val local = if (playingPodcast) NativePodcastDownloads(applicationContext).localUri(url) else null
                when (NativePodcastPlaybackSource.choose(local != null, playingPodcast && podcastLocalOnly)) {
                    NativePodcastPlaybackSource.Choice.LOCAL -> candidate.setDataSource(applicationContext, requireNotNull(local))
                    NativePodcastPlaybackSource.Choice.NETWORK -> candidate.setDataSource(url)
                    NativePodcastPlaybackSource.Choice.UNAVAILABLE -> error("download unavailable")
                }
            }
            if(state.value.cinema) {
                candidate.setOnTimedTextListener { source, cue ->
                    val current = state.value
                    if (source === player && current.trackIndex >= 0)
                        state.value = current.copy(cueText = cue?.text.orEmpty().take(4096))
                }
                cinemaSurface?.takeIf { it.isValid }?.let { candidate.setSurface(it) }
                candidate.setOnVideoSizeChangedListener { source,width,height ->
                    if(player === source && state.value.cinema) state.value=state.value.copy(videoWidth=width.coerceAtLeast(0),videoHeight=height.coerceAtLeast(0))
                }
            }
            candidate.setOnSeekCompleteListener { source ->
                if (source !== player || !state.value.cinema || cinemaSeekQueue.target == null) return@setOnSeekCompleteListener
                handler.removeCallbacks(cinemaSeekTimeout)
                val next = cinemaSeekQueue.complete()
                if (next != null) issueCinemaSeek(next)
                else {
                    val current = state.value
                    val position = runCatching { source.currentPosition }.getOrDefault(current.position).coerceIn(0, current.duration)
                    state.value = current.copy(position = position, cueText = "")
                    persist()
                    updateSession()
                }
            }
            candidate.setOnPreparedListener {
                if (player !== it) return@setOnPreparedListener
                handler.removeCallbacks(preparationTimeout)
                prepared = true
                val duration = it.duration.coerceAtLeast(0)
                val position = if (duration > 0) state.value.position.coerceIn(0, duration) else 0
                state.value = state.value.copy(preparing = false, duration = duration, position = position, failed = false, driveFailure = null, videoWidth = if(state.value.cinema) it.videoWidth else 0, videoHeight = if(state.value.cinema) it.videoHeight else 0)
                if (state.value.cinema) {
                    val source = it
                    val tracks = runCatching {
                        source.trackInfo.mapIndexedNotNull { index, info ->
                            if (info.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT)
                                NativeVideoTrack(index, info.language.orEmpty().take(32)) else null
                        }
                    }.getOrDefault(emptyList())
                    state.value = state.value.copy(videoTracks = tracks, trackIndex = -1, cueText = "")
                }
                if (state.value.musicId.isNotBlank()) applyEqualizer()
                if (duration == 0 && state.value.musicId.isBlank() && !state.value.onlineMusic) prefs.edit().remove(key(if(state.value.cinema) "cinema:"+url else url)).apply()
                if (position > 0) {
                    if (state.value.cinema) {
                        seek(position)
                        if (!prepared) return@setOnPreparedListener
                    } else if (runCatching { it.seekTo(position) }.isFailure) { fail(); return@setOnPreparedListener }
                }
                if (pendingPlay && NativePlaybackOwner.arbiter.owns(lease)) {
                    // Keep the Pause action available even if preparation
                    // completed while waiting for transient focus to return.
                    if (musicFocus.waitingForGain) state.value = state.value.copy(playing = true)
                    play()
                } else updateNotification()
                releaseMusicPreparationWakeLock()
            }
            candidate.setOnCompletionListener {
                if (player === it) {
                    if (state.value.musicId.isNotBlank()) {
                        // A completion already queued when focus was lost must
                        // not open a new track until the system returns focus.
                        if (musicFocus.waitingForGain) musicCompletedWhileWaiting = true
                        else if (state.value.playing) moveMusic(true, completed = true)
                        return@setOnCompletionListener
                    }
                    if (state.value.cinema && state.value.playing && NativePlaybackOwner.arbiter.owns(lease) &&
                        cinemaIndex + 1 in cinemaParts.indices && cinemaRequest.get()==null) {
                        prefs.edit().remove(key("cinema:"+state.value.url)).apply()
                        handler.removeCallbacks(ticker)
                        handler.removeCallbacks(bufferingTimeout)
                        releasePlayer()
                        cinemaIndex++
                        openCinemaPart(resume=false)
                        return@setOnCompletionListener
                    }
                    if (playingPodcast) {
                        clearCompletedPodcast(state.value.url)
                        val completedUrl = state.value.url
                        runCatching { podcastLibrary.removePending(completedUrl) }
                        ioScope.launch {
                            runCatching { NativePodcastDownloads(applicationContext).removePlayedCopy(completedUrl) }
                        }
                    }
                    if (playingPodcast && state.value.playing && NativePlaybackOwner.arbiter.owns(lease)) {
                        val finishedUrl = state.value.url
                        val next = if(playingPodcastQueue)
                            runCatching { podcastLibrary.completeQueued(finishedUrl) }.getOrNull()
                        else if(podcastContinuous(this)) podcastUpcoming.firstOrNull()?.also {
                            podcastUpcoming = podcastUpcoming.drop(1)
                        } else null
                        if (next != null) {
                            runCatching { podcastLibrary.saveEpisodeDetails(next) }
                            prefs.edit().remove(key(finishedUrl)).apply()
                            handler.removeCallbacks(ticker)
                            handler.removeCallbacks(bufferingTimeout)
                            releasePlayer()
                            state.value = NativeStreamState(
                                title = next.title.take(250), url = next.url, preparing = true, podcast = true,
                                position = prefs.getInt(key(next.url), 0).coerceAtLeast(0)
                            )
                            showForeground()
                            prepare()
                            return@setOnCompletionListener
                        }
                    }
                    if (state.value.cinema) {
                        handler.removeCallbacks(cinemaSeekTimeout)
                        cinemaSeekQueue.reset()
                    }
                    playingPodcastQueue = false
                    podcastUpcoming = emptyList()
                    cancelPodcastSleep()
                    pendingPlay = false
                    state.value = state.value.copy(playing = false, position = 0)
                    if (state.value.duration > 0) {
                        runCatching { it.seekTo(0) }
                        persist()
                    } else releasePlayer()
                    NativePlaybackOwner.arbiter.release(lease)
                    abandonFocus()
                    handler.removeCallbacks(ticker)
                    handler.removeCallbacks(bufferingTimeout)
                    updateNotification()
                }
            }
            candidate.setOnInfoListener { source, what, _ ->
                if (player === source) {
                    when (what) {
                        MediaPlayer.MEDIA_INFO_BUFFERING_START -> {
                            handler.removeCallbacks(bufferingTimeout)
                            handler.postDelayed(bufferingTimeout, 30000)
                        }
                        MediaPlayer.MEDIA_INFO_BUFFERING_END -> handler.removeCallbacks(bufferingTimeout)
                    }
                }
                false
            }
            candidate.setOnErrorListener { failed, _, _ ->
                if (player === failed) fail()
                true
            }
            candidate.prepareAsync()
        } catch (_: Exception) { fail() }
    }

    private fun play() {
        if (expireMusicSleep()) return
        if (state.value.url.isBlank()) return
        if (musicFocus.waitingForGain) { updateNotification(); return }
        val deadline = podcastSleepDeadline.value
        if (playingPodcast && deadline != 0L && SystemClock.elapsedRealtime() >= deadline) {
            cancelPodcastSleep()
        }
        if (!prepared) {
            if (driveLoad != null) return
            if (player == null) {
                state.value = state.value.copy(preparing = true, failed = false, driveFailure = null)
                showForeground()
                if (driveRequest != null) prepareDrive() else prepare()
            } else {
                pendingPlay = true
                NativePlaybackOwner.arbiter.claim(lease)
            }
            return
        }
        showForeground()
        if (!acquireFocus()) { fail(); return }
        if (isMusicPlayback() && !setMusicDucked(musicFocus.ducked)) { fail(); return }
        NativePlaybackOwner.arbiter.claim(lease)
        pendingPlay = false
        try {
            player?.start()
            if (playingPodcast) {
                applyPodcastSpeed()
                val episode = state.value
                runCatching { podcastLibrary.recordPlayback(NativeEpisode(episode.title, episode.url)) }
            }
            val id = state.value.musicId
            if (id.isNotBlank() && !recorded) {
                persist()
                recorded = true
                ioScope.launch {
                    val result = runCatching { NativeMusicStore(applicationContext).use { it.recordPlayback(id) } }
                    if (result.isSuccess) withContext(Dispatchers.Main) { musicHistoryRevision.value++ }
                }
            }
            state.value = state.value.copy(playing = true, failed = false, driveFailure = null, preparing = false)
            handler.removeCallbacks(ticker)
            handler.post(ticker)
            updateNotification()
        } catch (_: Exception) { fail() }
    }

    private fun applyPodcastSpeed() {
        val activePlayer = player ?: return
        val speed = podcastSpeed(this)
        appliedPodcastSpeed = runCatching {
            activePlayer.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1f)
            speed
        }.getOrElse { runCatching { activePlayer.playbackParams.speed }.getOrDefault(1f) }
    }

    private fun pause() {
        releaseMusicPreparationWakeLock()
        cancelDriveLoad()
        val cancelledInitialLoad = musicLoad != null && state.value.url.isBlank()
        cancelMusicLoad()
        pendingPlay = false
        handler.removeCallbacks(preparationTimeout)
        handler.removeCallbacks(bufferingTimeout)
        if (prepared) {
            if (state.value.duration > 0) {
                val position = (cinemaSeekQueue.target ?: runCatching { player?.currentPosition ?: state.value.position }.getOrDefault(state.value.position)).coerceIn(0, state.value.duration)
                runCatching { player?.pause() }
                state.value = state.value.copy(position = position, playing = false)
                persist()
            } else {
                releasePlayer(keepLocalSource = state.value.cinema)
                state.value = state.value.copy(position = 0, playing = false)
            }
        } else {
            if (player != null) releasePlayer(keepLocalSource = state.value.cinema)
            state.value = state.value.copy(playing = false, preparing = false)
        }
        handler.removeCallbacks(ticker)
        NativePlaybackOwner.arbiter.release(lease)
        abandonFocus()
        if (cancelledInitialLoad) {
            state.value = NativeStreamState()
            stopForeground(true)
            foreground = false
        } else updateNotification()
    }

    private fun seek(position: Int) {
        if (!prepared || state.value.duration <= 0) return
        val target = position.coerceIn(0, state.value.duration)
        if (state.value.cinema) {
            if (cinemaSeekQueue.target == null) cinemaSeekOrigin = state.value.position
            val launch = cinemaSeekQueue.request(target)
            state.value = state.value.copy(position = target, cueText = "")
            if (launch != null) issueCinemaSeek(launch)
            updateSession()
            return
        }
        runCatching { player?.seekTo(target) ?: error("Player unavailable") }.onSuccess {
            state.value = state.value.copy(position = target, cueText = "")
            persist()
            updateSession()
        }.onFailure { fail() }
    }

    private fun issueCinemaSeek(target: Int) {
        handler.removeCallbacks(cinemaSeekTimeout)
        runCatching { player?.seekTo(target) ?: error("Player unavailable") }
            .onSuccess { handler.postDelayed(cinemaSeekTimeout, 30_000L) }
            .onFailure { fail() }
    }

    private fun applyEqualizer() {
        if (state.value.musicId.isBlank() || !prepared) return
        val sessionId = player?.audioSessionId ?: return
        if (sessionId <= 0) return
        val success = runCatching {
            val effect = equalizer ?: Equalizer(0, sessionId).also { equalizer = it }
            NativeMusicEqualizer.apply(effect, NativeMusicEqualizer.resolve(this, musicTracks[state.value.musicId], playlistId))
        }.isSuccess
        if (!success) { runCatching { equalizer?.release() }; equalizer = null }
        state.value = state.value.copy(eqAvailable = success)
    }

    private fun releasePlayer(keepLocalSource: Boolean = false) {
        runCatching { equalizer?.release() }
        equalizer = null
        cinemaSource?.close(); cinemaSource=null
        if (!keepLocalSource) localVideo = null
        if (state.value.cinema) state.value = state.value.copy(videoTracks = emptyList(), trackIndex = -1, cueText = "")
        val old = player
        player = null
        handler.removeCallbacks(cinemaSeekTimeout)
        cinemaSeekQueue.reset()
        musicVolumeDucked = false
        musicCompletedWhileWaiting = false
        prepared = false
        runCatching { old?.release() }
    }

    private fun fail(driveFailure: NativeCinemaDrive.Failure? = cinemaSource?.driveFailure) {
        releaseMusicPreparationWakeLock()
        cancelDriveLoad()
        cancelMusicSleep()
        // MediaPlayer may already be in Error; retain the last valid sampled position.
        podcastUpcoming = emptyList()
        pendingPlay = false
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(preparationTimeout)
        handler.removeCallbacks(bufferingTimeout)
        if (state.value.cinema && cinemaSeekQueue.target != null) {
            state.value = state.value.copy(position = cinemaSeekOrigin)
        }
        persist()
        // Retain the already-authorized local document in memory for Retry.
        // Explicit stop or replacement still clears it.
        releasePlayer(keepLocalSource = state.value.cinema)
        NativePlaybackOwner.arbiter.release(lease)
        abandonFocus()
        state.value = state.value.copy(failed = true, preparing = false, playing = false, videoWidth = 0, videoHeight = 0, driveFailure = driveFailure)
        updateNotification()
    }

    private fun stop() {
        podcastUpcoming = emptyList()
        cancelMusicSleep()
        cancelPodcastSleep()
        pause()
        releasePlayer()
        cinemaRequest.set(null)
        driveRequest = null
        cinemaAccount = null
        cinemaParts = emptyList()
        state.value = NativeStreamState()
        musicQueue.clear()
        musicTracks = emptyMap()
        stopForeground(true)
        foreground = false
        stopSelf()
    }

    private fun command(action: String, code: Int): PendingIntent = PendingIntent.getService(this, code,
        Intent(this, NativeStreamPlaybackService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun updateSession() {
        val s = state.value
        session?.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, s.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, s.musicArtist).putString(MediaMetadata.METADATA_KEY_ALBUM, s.musicAlbum)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, s.duration.toLong()).build())
        session?.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_STOP or (if (s.musicId.isNotBlank()) PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS else 0L) or (if (s.duration > 0 && prepared) PlaybackState.ACTION_SEEK_TO or
                    PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND else 0L))
            .setState(if (s.preparing || musicFocus.waitingForGain) PlaybackState.STATE_BUFFERING else if (s.playing) PlaybackState.STATE_PLAYING
                else if (s.failed) PlaybackState.STATE_ERROR else PlaybackState.STATE_PAUSED,
                s.position.toLong(), when {
                    !s.playing || musicFocus.waitingForGain -> 0f
                    playingPodcast -> appliedPodcastSpeed
                    else -> 1f
                }).build())
    }

    private fun notification(): Notification {
        val s = state.value
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        builder.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(s.title)
            .setContentText(if (s.musicId.isNotBlank() || s.onlineMusic) NativeMusicText.get(language, "title") else if(s.cinema) NativeCinemaText.get(language,"title") else "TifloAcosta · Podcast").setOnlyAlertOnce(true).setOngoing(s.playing || s.preparing)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setStyle(Notification.MediaStyle().setMediaSession(session?.sessionToken).setShowActionsInCompactView(0, 1))
            .addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,
                if (s.playing || pendingPlay) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play),
                NativePodcastStrings.get(language, if (s.playing || pendingPlay) "pause" else "play"), command(TOGGLE, 47081)).build())
            .addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,
                android.R.drawable.ic_menu_close_clear_cancel), NativeStreamLabels.stop(language), command(STOP, 47082)).build())
        if (launch != null) builder.setContentIntent(PendingIntent.getActivity(this, 47083, launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        return builder.build()
    }

    private fun showForeground() {
        updateSession()
        startForeground(NOTIFICATION, notification())
        foreground = true
    }

    private fun updateNotification() {
        updateSession()
        if (state.value.url.isNotBlank() || state.value.musicId.isNotBlank()) {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification())
            val holdMusicForeground = isMusicPlayback() && (pendingPlay || musicFocus.waitingForGain)
            if (foreground && !state.value.playing && !state.value.preparing && !holdMusicForeground) {
                stopForeground(false)
                foreground = false
            }
        }
    }

    override fun onDestroy() {
        cancelMusicSleep()
        cancelPodcastSleep()
        pause()
        releasePlayer()
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(noisy) }
        session?.release()
        driveRequest = null
        cinemaAccount = null
        cinemaParts = emptyList()
        cinemaRequest.set(null)
        ioScope.cancel()
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)
        state.value = NativeStreamState()
        cinemaSurface = null
        if(activeService === this) activeService = null
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}

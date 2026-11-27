package fr.swann.swannp3.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import fr.swann.swannp3.MainActivity
import fr.swann.swannp3.audio.AudioFx
import fr.swann.swannp3.audio.EqAnalyzerProcessor
import fr.swann.swannp3.data.Prefs
import fr.swann.swannp3.data.QueueStore
import fr.swann.swannp3.data.Track
import fr.swann.swannp3.widget.RetroWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Minuteur de sommeil partagé entre l'interface et le service. */
object SleepTimer {
    sealed class State {
        data object Off : State()
        data class At(val endElapsed: Long) : State()
        data object EndOfTrack : State()
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = _state

    fun startMinutes(min: Int) {
        _state.value = State.At(SystemClock.elapsedRealtime() + min * 60_000L)
    }

    fun endOfTrack() {
        _state.value = State.EndOfTrack
    }

    fun cancel() {
        _state.value = State.Off
    }
}

@OptIn(UnstableApi::class)
class FxRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink = SyncAudioSink(
        DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf<AudioProcessor>(EqAnalyzerProcessor()))
            .setEnableFloatOutput(false)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .build()
    )
}

/**
 * Enveloppe du moteur de sortie audio : relève l'horodatage des tampons entrants et la
 * position réellement jouée (ExoPlayer y inclut la latence de la sortie, Bluetooth compris).
 * L'analyseur s'en sert pour afficher exactement ce qu'on entend.
 */
@OptIn(UnstableApi::class)
class SyncAudioSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        AudioFx.inputPtsUs = presentationTimeUs
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val p = super.getCurrentPositionUs(sourceEnded)
        if (p != AudioSink.CURRENT_POSITION_NOT_SET) {
            AudioFx.playoutUs = p
            AudioFx.playoutNanos = System.nanoTime()
        }
        return p
    }

    override fun flush() {
        super.flush()
        AudioFx.playoutUs = Long.MIN_VALUE
        AudioFx.analyzer.reset()
    }
}

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sleepJob: Job? = null
    private var queueSaveJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        AudioFx.init(this)
        player = ExoPlayer.Builder(this, FxRenderersFactory(this))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        val p = Prefs.state(this)
        player.volume = p.getFloat("volume", 1f)
        player.shuffleModeEnabled = p.getBoolean("shuffle", false)
        player.repeatMode = p.getInt("repeat", Player.REPEAT_MODE_OFF)
        restoreQueue()
        player.addListener(listener)

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(SessionCallback())
            .build()

        scope.launch { SleepTimer.state.collect { onSleepState(it) } }
        pushWidget()
    }

    private fun restoreQueue() {
        val saved = QueueStore.load(this)
        if (saved.tracks.isEmpty()) return
        player.setMediaItems(saved.tracks.map { it.toMediaItem() }, saved.index, saved.positionMs)
        player.prepare()
    }

    private val listener = object : Player.Listener {
        override fun onEvents(p: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) scheduleQueueSave()
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                )
            ) {
                saveState()
                pushWidget()
            }
            if (events.containsAny(
                    Player.EVENT_VOLUME_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                )
            ) {
                Prefs.state(this@PlaybackService).edit()
                    .putFloat("volume", p.volume)
                    .putBoolean("shuffle", p.shuffleModeEnabled)
                    .putInt("repeat", p.repeatMode)
                    .apply()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                SleepTimer.state.value is SleepTimer.State.EndOfTrack
            ) {
                SleepTimer.cancel()
            }
            if (!playWhenReady) saveState()
        }
    }

    private fun snapshotTracks(): List<Track> =
        (0 until player.mediaItemCount).map { Track.fromMediaItem(player.getMediaItemAt(it)) }

    private fun scheduleQueueSave() {
        queueSaveJob?.cancel()
        queueSaveJob = scope.launch {
            delay(700)
            val tracks = snapshotTracks()
            withContext(Dispatchers.IO) { QueueStore.saveTracks(this@PlaybackService, tracks) }
        }
    }

    private fun saveState() {
        QueueStore.saveState(this, player.currentMediaItemIndex, player.currentPosition)
    }

    private fun pushWidget() {
        val idx = player.currentMediaItemIndex
        val item = if (player.mediaItemCount > 0 && idx in 0 until player.mediaItemCount) player.getMediaItemAt(idx) else null
        val title = item?.let { "${idx + 1}. " + Track.fromMediaItem(it).displayName } ?: ""
        RetroWidget.push(this, title, player.isPlaying)
    }

    private fun onSleepState(s: SleepTimer.State) {
        sleepJob?.cancel()
        AudioFx.fadeGain = 1f
        player.pauseAtEndOfMediaItems = s is SleepTimer.State.EndOfTrack
        if (s is SleepTimer.State.At) {
            sleepJob = scope.launch {
                while (true) {
                    val left = s.endElapsed - SystemClock.elapsedRealtime()
                    if (left <= 0) {
                        player.pause()
                        AudioFx.fadeGain = 1f
                        SleepTimer.cancel()
                        break
                    }
                    AudioFx.fadeGain = if (left < FADE_MS) left / FADE_MS.toFloat() else 1f
                    delay(200)
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveState()
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0 || p.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        saveState()
        QueueStore.saveTracks(this, snapshotTracks())
        scope.cancel()
        AudioFx.fadeGain = 1f
        session?.run {
            player.release()
            release()
        }
        session = null
        RetroWidget.push(this, null, false)
        super.onDestroy()
    }

    private inner class SessionCallback : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map { resolve(it) }.toMutableList())

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val saved = QueueStore.load(this@PlaybackService)
            if (saved.tracks.isEmpty()) return Futures.immediateFailedFuture(UnsupportedOperationException("File vide"))
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    saved.tracks.map { it.toMediaItem() }, saved.index, saved.positionMs,
                )
            )
        }
    }

    private fun resolve(item: MediaItem): MediaItem {
        val uri = item.requestMetadata.mediaUri ?: item.localConfiguration?.uri ?: Uri.parse(item.mediaId)
        return item.buildUpon().setUri(uri).build()
    }

    companion object {
        private const val FADE_MS = 20_000L
    }
}

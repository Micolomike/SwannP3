package fr.swann.swannp3.external

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.audiofx.Visualizer
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

/**
 * Service vide : il n'existe que pour qu'Android autorise SwannP3 à voir
 * les lecteurs en cours (Deezer…) via l'« accès aux notifications ».
 */
class NotifListener : NotificationListenerService()

/** Télécommande d'un lecteur externe (Deezer en priorité). */
object ExternalHub {
    const val DEEZER = "deezer.android.app"

    data class Info(
        val pkg: String,
        val title: String,
        val artist: String,
        val album: String,
        val art: Bitmap?,
        val durationMs: Long,
        val playing: Boolean,
        val positionMs: Long,
        val updateTime: Long,
        val speed: Float,
    )

    private val _info = MutableStateFlow<Info?>(null)
    val info: StateFlow<Info?> = _info
    val notifAccess = MutableStateFlow(false)
    val micGranted = MutableStateFlow(false)
    val bluetooth = MutableStateFlow(false)

    private var appCtx: Context? = null
    private var visible = false
    private var wanted = false
    private var msm: MediaSessionManager? = null
    private var ctrl: MediaController? = null
    private val handler = Handler(Looper.getMainLooper())

    fun setVisible(ctx: Context, v: Boolean) {
        appCtx = ctx.applicationContext
        visible = v
        refresh()
    }

    fun setWanted(ctx: Context, v: Boolean) {
        appCtx = ctx.applicationContext
        wanted = v
        refresh()
    }

    fun refresh() {
        val ctx = appCtx ?: return
        notifAccess.value = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
        micGranted.value = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val run = visible && wanted
        if (run && notifAccess.value) startSessions(ctx) else stopSessions()
        if (run && micGranted.value) OutputCapture.start() else OutputCapture.stop()
        handler.removeCallbacks(routeLoop)
        if (run) handler.post(routeLoop)
    }

    private val routeLoop = object : Runnable {
        override fun run() {
            val ctx = appCtx ?: return
            val am = ctx.getSystemService(AudioManager::class.java)
            bluetooth.value = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
            } ?: false
            handler.postDelayed(this, 2000)
        }
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        pick(list ?: emptyList())
    }

    private fun startSessions(ctx: Context) {
        if (msm != null) return
        val m = ctx.getSystemService(MediaSessionManager::class.java) ?: return
        val comp = ComponentName(ctx, NotifListener::class.java)
        try {
            m.addOnActiveSessionsChangedListener(sessionsListener, comp, handler)
            msm = m
            pick(m.getActiveSessions(comp))
        } catch (e: SecurityException) {
            notifAccess.value = false
        }
    }

    private fun stopSessions() {
        msm?.let { runCatching { it.removeOnActiveSessionsChangedListener(sessionsListener) } }
        msm = null
        ctrl?.unregisterCallback(callback)
        ctrl = null
        _info.value = null
    }

    private fun pick(list: List<MediaController>) {
        val self = appCtx?.packageName
        val others = list.filter { it.packageName != self }
        val c = others.firstOrNull { it.packageName == DEEZER }
            ?: others.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: others.firstOrNull()
        if (c?.sessionToken == ctrl?.sessionToken) {
            publish(); return
        }
        ctrl?.unregisterCallback(callback)
        ctrl = c
        c?.registerCallback(callback, handler)
        publish()
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onSessionDestroyed() {
            ctrl?.unregisterCallback(this)
            ctrl = null
            publish()
        }
    }

    private fun publish() {
        val c = ctrl
        if (c == null) {
            _info.value = null; return
        }
        val md = c.metadata
        val st = c.playbackState
        val art = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        _info.value = Info(
            pkg = c.packageName,
            title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: "",
            artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: "",
            album = md?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "",
            art = art,
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L,
            playing = st?.state == PlaybackState.STATE_PLAYING,
            positionMs = st?.position?.coerceAtLeast(0L) ?: 0L,
            updateTime = st?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime(),
            speed = st?.playbackSpeed ?: 1f,
        )
    }

    // ---------- Commandes ----------
    fun positionMs(): Long {
        val i = _info.value ?: return 0L
        if (!i.playing) return i.positionMs
        val p = i.positionMs + ((SystemClock.elapsedRealtime() - i.updateTime) * i.speed).toLong()
        return if (i.durationMs > 0) p.coerceIn(0L, i.durationMs) else p
    }

    fun play() { ctrl?.transportControls?.play() }
    fun pause() {
        val c = ctrl ?: return
        if (_info.value?.playing == true) c.transportControls.pause() else c.transportControls.play()
    }
    fun stop() { ctrl?.transportControls?.pause() }
    fun next() { ctrl?.transportControls?.skipToNext() }
    fun previous() { ctrl?.transportControls?.skipToPrevious() }
    fun seekTo(ms: Long) { ctrl?.transportControls?.seekTo(ms.coerceAtLeast(0L)) }

    fun systemVolume(): Float {
        val am = appCtx?.getSystemService(AudioManager::class.java) ?: return 0f
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    fun setSystemVolume(v: Float) {
        val am = appCtx?.getSystemService(AudioManager::class.java) ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, (v * max).toInt().coerceIn(0, max), 0) }
    }

    fun launchDeezer(ctx: Context): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(DEEZER) ?: return false
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    fun appName(pkg: String): String = when (pkg) {
        DEEZER -> "Deezer"
        else -> runCatching {
            val pm = appCtx!!.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }
}

/**
 * Capture de la sortie son globale du téléphone (API Visualizer d'Android, session 0).
 * Nécessite l'autorisation micro ; certains téléphones renvoient du silence.
 */
object OutputCapture {
    enum class Status { OFF, OK, BLOCKED }

    val status = MutableStateFlow(Status.OFF)
    /** Instant (nanoTime) depuis lequel la capture ne renvoie que du silence, 0 sinon. */
    @Volatile var silentSince = 0L
        private set

    private var vis: Visualizer? = null
    private var bytes = ByteArray(1024)
    private const val HIST = 120
    private var hist = Array(HIST) { FloatArray(1024) }
    private val histT = LongArray(HIST)
    private var histCount = 0L
    var size = 1024
        private set

    fun start() {
        if (vis != null) return
        try {
            val v = Visualizer(0)
            v.enabled = false
            val range = Visualizer.getCaptureSizeRange()
            val cs = 1024.coerceIn(range[0], range[1])
            v.captureSize = cs
            v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED
            v.enabled = true
            size = cs
            bytes = ByteArray(cs)
            hist = Array(HIST) { FloatArray(cs) }
            histCount = 0L
            silentSince = 0L
            vis = v
            status.value = Status.OK
        } catch (t: Throwable) {
            vis = null
            status.value = Status.BLOCKED
        }
    }

    fun stop() {
        vis?.let { v -> runCatching { v.enabled = false; v.release() } }
        vis = null
        if (status.value == Status.OK) status.value = Status.OFF
    }

    fun rateHz(): Int = vis?.samplingRate?.div(1000)?.takeIf { it > 0 } ?: 48000

    /**
     * Capture l'instant présent et renvoie dans [out] le relevé d'il y a [delayMs]
     * (pour se caler sur le retard d'une enceinte Bluetooth si besoin).
     */
    fun read(out: FloatArray, delayMs: Int): Boolean {
        val v = vis ?: return false
        val r = try { v.getWaveForm(bytes) } catch (t: Throwable) { -1 }
        if (r != Visualizer.SUCCESS) return false
        val now = System.nanoTime()
        val slot = hist[(histCount % HIST).toInt()]
        var energy = 0f
        for (i in 0 until size) {
            val s = ((bytes[i].toInt() and 0xFF) - 128) / 128f
            slot[i] = s
            energy += abs(s)
        }
        if (energy == 0f) { if (silentSince == 0L) silentSince = now } else silentSince = 0L
        histT[(histCount % HIST).toInt()] = now
        histCount++
        val target = now - delayMs.coerceAtLeast(0) * 1_000_000L
        var k = histCount - 1
        val first = maxOf(0L, histCount - HIST)
        while (k >= first) {
            val m = (k % HIST).toInt()
            if (histT[m] <= target) {
                val src = hist[m]
                val n = minOf(out.size, size)
                // Aligne à droite si les tailles diffèrent
                val off = out.size - n
                for (i in 0 until off) out[i] = 0f
                for (i in 0 until n) out[off + i] = src[size - n + i]
                return true
            }
            k--
        }
        return false
    }
}

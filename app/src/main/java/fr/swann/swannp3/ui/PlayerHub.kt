package fr.swann.swannp3.ui

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import fr.swann.swannp3.data.Track
import fr.swann.swannp3.playback.PlaybackService
import kotlinx.coroutines.flow.MutableStateFlow

/** Lien entre l'interface et le service de lecture (MediaController). */
class PlayerHub(private val app: Context) {

    private var future: ListenableFuture<MediaController>? = null
    var controller: MediaController? = null
        private set

    val items = MutableStateFlow<List<Track>>(emptyList())
    val currentIndex = MutableStateFlow(-1)
    val isPlaying = MutableStateFlow(false)
    val stopped = MutableStateFlow(true)
    val shuffle = MutableStateFlow(false)
    val repeat = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val volume = MutableStateFlow(1f)
    val connected = MutableStateFlow(false)

    private val pending = ArrayList<(MediaController) -> Unit>()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val c = controller ?: return
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) refreshItems(c)
            refreshState(c)
        }
    }

    fun connect() {
        if (future != null) return
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val f = MediaController.Builder(app, token).buildAsync()
        future = f
        f.addListener({
            val c = runCatching { f.get() }.getOrNull() ?: return@addListener
            if (future !== f) {
                c.release(); return@addListener
            }
            controller = c
            c.addListener(listener)
            refreshItems(c)
            refreshState(c)
            stopped.value = !c.playWhenReady && c.currentPosition < 500
            connected.value = true
            val todo = ArrayList(pending)
            pending.clear()
            todo.forEach { it(c) }
        }, ContextCompat.getMainExecutor(app))
    }

    fun release() {
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
        connected.value = false
    }

    private fun withC(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else pending.add(block)
    }

    private fun refreshItems(c: MediaController) {
        items.value = (0 until c.mediaItemCount).map { Track.fromMediaItem(c.getMediaItemAt(it)) }
    }

    private fun refreshState(c: MediaController) {
        currentIndex.value = if (c.mediaItemCount == 0) -1 else c.currentMediaItemIndex
        isPlaying.value = c.isPlaying
        shuffle.value = c.shuffleModeEnabled
        repeat.value = c.repeatMode
        volume.value = c.volume
        if (c.playWhenReady) stopped.value = false
        if (c.playbackState == Player.STATE_ENDED) stopped.value = true
    }

    // ---------- Lecture ----------
    fun positionMs(): Long = controller?.currentPosition ?: 0L

    fun durationMs(): Long {
        val c = controller ?: return 0L
        val d = c.duration
        if (d != C.TIME_UNSET && d > 0) return d
        return items.value.getOrNull(currentIndex.value)?.durationMs ?: 0L
    }

    fun play() = withC { c ->
        if (c.mediaItemCount == 0) return@withC
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(c.currentMediaItemIndex)
        stopped.value = false
        c.play()
    }

    fun pause() = withC { c ->
        if (stopped.value) return@withC
        if (c.isPlaying) c.pause() else if (c.mediaItemCount > 0) play()
    }

    fun pauseIfPlaying() = withC { if (it.isPlaying) it.pause() }

    fun stop() = withC { c ->
        c.pause()
        c.seekTo(0)
        stopped.value = true
    }

    fun next() = withC { it.seekToNextMediaItem() }
    fun previous() = withC { it.seekToPreviousMediaItem() }

    fun playAt(index: Int) = withC { c ->
        if (index !in 0 until c.mediaItemCount) return@withC
        c.seekToDefaultPosition(index)
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        stopped.value = false
        c.play()
    }

    fun seekTo(ms: Long) = withC { c ->
        c.seekTo(ms.coerceAtLeast(0))
        if (stopped.value) { stopped.value = false }
    }

    fun setVolume(v: Float) = withC { it.volume = v.coerceIn(0f, 1f) }
    fun toggleShuffle() = withC { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = withC {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    // ---------- Playlist ----------
    fun replaceAll(tracks: List<Track>, startIndex: Int = 0, play: Boolean = false) = withC { c ->
        if (tracks.isEmpty()) {
            c.clearMediaItems(); stopped.value = true; return@withC
        }
        c.setMediaItems(tracks.map { it.toMediaItem() }, startIndex.coerceIn(0, tracks.size - 1), 0L)
        c.prepare()
        stopped.value = !play
        if (play) c.play()
    }

    fun addTracks(tracks: List<Track>, play: Boolean = false) = withC { c ->
        if (tracks.isEmpty()) return@withC
        val start = c.mediaItemCount
        c.addMediaItems(tracks.map { it.toMediaItem() })
        if (start == 0 || play) {
            c.seekToDefaultPosition(start)
            c.prepare()
            if (play) { stopped.value = false; c.play() }
        }
    }

    fun removeIndices(indices: Set<Int>) = withC { c ->
        val sorted = indices.filter { it in 0 until c.mediaItemCount }.sortedDescending()
        var i = 0
        while (i < sorted.size) {
            val hi = sorted[i]
            var lo = hi
            while (i + 1 < sorted.size && sorted[i + 1] == lo - 1) {
                lo--; i++
            }
            c.removeMediaItems(lo, hi + 1)
            i++
        }
    }

    fun keepIndices(indices: Set<Int>) = withC { c ->
        removeIndices((0 until c.mediaItemCount).filter { it !in indices }.toSet())
    }

    fun clear() = withC { c ->
        c.clearMediaItems()
        stopped.value = true
    }

    /** Réordonne la playlist (permutation des index actuels) en conservant le morceau en cours. */
    fun reorder(order: List<Int>) = withC { c ->
        val n = c.mediaItemCount
        if (n == 0 || order.size != n) return@withC
        val all: List<MediaItem> = (0 until n).map { c.getMediaItemAt(it) }
        val cur = c.currentMediaItemIndex
        val pos = c.currentPosition
        val pwr = c.playWhenReady
        val newIdx = order.indexOf(cur).coerceAtLeast(0)
        c.setMediaItems(order.map { all[it] }, newIdx, pos)
        c.prepare()
        c.playWhenReady = pwr
    }

    fun removeDuplicates() {
        val seen = HashSet<String>()
        val dup = HashSet<Int>()
        items.value.forEachIndexed { i, t -> if (!seen.add(t.uri)) dup += i }
        if (dup.isNotEmpty()) removeIndices(dup)
    }
}

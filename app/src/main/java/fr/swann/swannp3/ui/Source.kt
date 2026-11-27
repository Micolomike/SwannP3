package fr.swann.swannp3.ui

import fr.swann.swannp3.external.ExternalHub

/** Ce que pilotent l'afficheur et les boutons : SwannP3 lui-même, ou Deezer à distance. */
interface Source {
    fun playing(): Boolean
    fun stopped(): Boolean
    fun hasTrack(): Boolean
    fun positionMs(): Long
    fun durationMs(): Long
    fun play()
    fun pause()
    fun stop()
    fun next()
    fun previous()
    fun seekTo(ms: Long)
    fun volume(): Float
    fun setVolume(v: Float)
}

class InternalSource(private val hub: PlayerHub) : Source {
    override fun playing() = hub.isPlaying.value
    override fun stopped() = hub.stopped.value
    override fun hasTrack() = hub.currentIndex.value >= 0
    override fun positionMs() = hub.positionMs()
    override fun durationMs() = hub.durationMs()
    override fun play() = hub.play()
    override fun pause() = hub.pause()
    override fun stop() = hub.stop()
    override fun next() = hub.next()
    override fun previous() = hub.previous()
    override fun seekTo(ms: Long) = hub.seekTo(ms)
    override fun volume() = hub.volume.value
    override fun setVolume(v: Float) = hub.setVolume(v)
}

object ExternalSource : Source {
    private var volCache = 0f
    private var volAt = 0L

    override fun playing() = ExternalHub.info.value?.playing == true
    override fun stopped() = ExternalHub.info.value == null
    override fun hasTrack() = ExternalHub.info.value != null
    override fun positionMs() = ExternalHub.positionMs()
    override fun durationMs() = ExternalHub.info.value?.durationMs ?: 0L
    override fun play() = ExternalHub.play()
    override fun pause() = ExternalHub.pause()
    override fun stop() = ExternalHub.stop()
    override fun next() = ExternalHub.next()
    override fun previous() = ExternalHub.previous()
    override fun seekTo(ms: Long) = ExternalHub.seekTo(ms)

    override fun volume(): Float {
        val now = System.currentTimeMillis()
        if (now - volAt > 500) {
            volCache = ExternalHub.systemVolume(); volAt = now
        }
        return volCache
    }

    override fun setVolume(v: Float) {
        ExternalHub.setSystemVolume(v)
        volCache = v
        volAt = System.currentTimeMillis()
    }
}

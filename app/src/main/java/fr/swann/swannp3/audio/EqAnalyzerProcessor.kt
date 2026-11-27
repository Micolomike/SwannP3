package fr.swann.swannp3.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Processeur audio inséré dans ExoPlayer :
 *  - égaliseur graphique 10 bandes (filtres biquad « peaking », ±12 dB) + préampli
 *  - balance gauche / droite, fondu du minuteur de sommeil
 *  - copie du signal vers l'analyseur de spectre
 */
@OptIn(UnstableApi::class)
class EqAnalyzerProcessor : BaseAudioProcessor() {

    private val nb = AudioFx.BANDS
    private val maxCh = 8
    private var ch = 2
    private var rate = 44100

    private val b0 = DoubleArray(nb)
    private val b1 = DoubleArray(nb)
    private val b2 = DoubleArray(nb)
    private val a1 = DoubleArray(nb)
    private val a2 = DoubleArray(nb)
    private val active = BooleanArray(nb)
    private val z1 = DoubleArray(nb * maxCh)
    private val z2 = DoubleArray(nb * maxCh)
    private var preLin = 1.0
    private var coefVersion = -1
    private var lastEq = false
    private var scratch = FloatArray(4096)
    private var lastRawPts = Long.MIN_VALUE
    private var framesSincePts = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount > maxCh) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun onFlush() {
        ch = inputAudioFormat.channelCount.coerceAtLeast(1)
        rate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        AudioFx.sampleRate = rate
        AudioFx.channels = ch
        z1.fill(0.0)
        z2.fill(0.0)
        coefVersion = -1
        lastRawPts = Long.MIN_VALUE
        framesSincePts = 0L
    }

    override fun onReset() {
        z1.fill(0.0)
        z2.fill(0.0)
        coefVersion = -1
    }

    private fun updateCoefs() {
        coefVersion = AudioFx.version
        val gains = AudioFx.gainsDb
        preLin = 10.0.pow(AudioFx.preampDb / 20.0)
        val q = 1.2
        for (b in 0 until nb) {
            val g = gains[b].toDouble()
            val f = AudioFx.FREQS[b].toDouble()
            if (abs(g) < 0.05 || f >= rate * 0.45) {
                active[b] = false
                continue
            }
            val a = 10.0.pow(g / 40.0)
            val w0 = 2.0 * PI * f / rate
            val alpha = sin(w0) / (2.0 * q)
            val cw = cos(w0)
            val a0 = 1.0 + alpha / a
            b0[b] = (1.0 + alpha * a) / a0
            b1[b] = (-2.0 * cw) / a0
            b2[b] = (1.0 - alpha * a) / a0
            a1[b] = (-2.0 * cw) / a0
            a2[b] = (1.0 - alpha / a) / a0
            active[b] = true
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val start = inputBuffer.position()
        val end = inputBuffer.limit()
        val bytes = end - start
        if (bytes <= 0) return
        val rawPts = AudioFx.inputPtsUs
        val ptsUs = if (rawPts == Long.MIN_VALUE) rawPts
        else if (rawPts == lastRawPts) rawPts + framesSincePts * 1_000_000L / rate
        else { lastRawPts = rawPts; framesSincePts = 0L; rawPts }
        if (coefVersion != AudioFx.version) updateCoefs()

        val eq = AudioFx.eqEnabled
        if (eq != lastEq) {
            z1.fill(0.0); z2.fill(0.0); lastEq = eq
        }
        val buf = inputBuffer.order(ByteOrder.nativeOrder())
        val out = replaceOutputBuffer(bytes)
        val frames = bytes / (2 * ch)
        if (scratch.size < frames) scratch = FloatArray(frames)

        val bal = AudioFx.balance
        val gL = if (bal > 0f) 1.0 - bal else 1.0
        val gR = if (bal < 0f) 1.0 + bal else 1.0
        val fade = AudioFx.fadeGain.toDouble()
        val pre = preLin

        for (f in 0 until frames) {
            var mono = 0.0
            for (c in 0 until ch) {
                var x = buf.short.toDouble() / 32768.0
                if (eq) {
                    x *= pre
                    for (b in 0 until nb) {
                        if (!active[b]) continue
                        val idx = b * maxCh + c
                        val y = b0[b] * x + z1[idx]
                        z1[idx] = b1[b] * x - a1[b] * y + z2[idx]
                        z2[idx] = b2[b] * x - a2[b] * y
                        x = y
                    }
                    x = softClip(x)
                }
                if (ch == 2) x *= if (c == 0) gL else gR
                x *= fade
                mono += x
                val s = (x * 32767.0).coerceIn(-32768.0, 32767.0)
                out.putShort(s.toInt().toShort())
            }
            scratch[f] = (mono / ch).toFloat()
        }
        inputBuffer.position(end)
        out.flip()
        AudioFx.analyzer.write(scratch, frames, ptsUs)
        framesSincePts += frames
    }

    private fun softClip(x: Double): Double {
        val ax = abs(x)
        if (ax <= 0.85) return x
        val y = 0.85 + 0.15 * tanh((ax - 0.85) / 0.15)
        return if (x < 0) -y else y
    }
}

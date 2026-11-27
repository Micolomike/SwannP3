package fr.swann.swannp3.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** FFT + regroupement en barres à échelle logarithmique (40 Hz … 16 kHz). */
class SpectrumAnalyzer(private val n: Int = 2048) {
    private val re = FloatArray(n)
    private val im = FloatArray(n)
    private val win = FloatArray(n) { i -> (0.5 - 0.5 * cos(2.0 * PI * i / (n - 1))).toFloat() }
    private var edgesRate = 0
    private var edges = IntArray(0)
    private var tilt = FloatArray(0)

    fun compute(x: FloatArray, rate: Int, out: FloatArray) {
        for (i in 0 until n) {
            re[i] = x[i] * win[i]
            im[i] = 0f
        }
        fft()
        if (rate != edgesRate || edges.size != out.size + 1) buildEdges(rate, out.size)
        val norm = 4f / n
        for (b in out.indices) {
            var m = 0f
            for (k in edges[b] until edges[b + 1]) {
                val mag = sqrt(re[k] * re[k] + im[k] * im[k])
                if (mag > m) m = mag
            }
            val db = 20f * log10(m * norm + 1e-9f) + tilt[b]
            out[b] = ((db + 64f) / 58f).coerceIn(0f, 1f)
        }
    }

    private fun buildEdges(rate: Int, bars: Int) {
        edgesRate = rate
        val fMin = 40.0
        val fMax = min(16000.0, rate / 2.0 * 0.95)
        val e = IntArray(bars + 1)
        for (b in 0..bars) {
            val f = fMin * (fMax / fMin).pow(b.toDouble() / bars)
            e[b] = (f * n / rate).roundToInt().coerceIn(1, n / 2 - 1)
        }
        for (b in 1..bars) if (e[b] <= e[b - 1]) e[b] = min(e[b - 1] + 1, n / 2)
        edges = e
        tilt = FloatArray(bars) { b ->
            val fc = fMin * (fMax / fMin).pow((b + 0.5) / bars)
            (2.5 * ln(fc / 1000.0) / ln(2.0)).toFloat()
        }
    }

    private fun fft() {
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wr = cos(ang).toFloat()
            val wi = sin(ang).toFloat()
            val half = len / 2
            var i = 0
            while (i < n) {
                var cr = 1f
                var ci = 0f
                for (k in 0 until half) {
                    val a = i + k
                    val b = a + half
                    val tr = re[b] * cr - im[b] * ci
                    val ti = re[b] * ci + im[b] * cr
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }
}

/** Dynamique visuelle façon lecteur des années 90 : montée rapide, chute douce, crêtes suspendues. */
class VisualEngine(val bars: Int = 20) {
    private val fftN = 2048
    private val samples = FloatArray(fftN)
    private val analyzer = SpectrumAnalyzer(fftN)
    private val target = FloatArray(bars)
    val levels = FloatArray(bars)
    val peaks = FloatArray(bars)
    private val hold = FloatArray(bars)
    val scope = FloatArray(576)
    var scopeLive = false
        private set
    private var lastNanos = 0L

    /** [auto] : synchro sur l'horloge de sortie ; [ms] : correction fine (auto) ou latence fixe (manuel). */
    fun update(nowNanos: Long, playing: Boolean, auto: Boolean, ms: Int) {
        val dt = if (lastNanos == 0L) 0.016f else ((nowNanos - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
        lastNanos = nowNanos
        val rate = AudioFx.sampleRate
        val ok = playing && (if (auto) AudioFx.analyzer.readSynced(samples, rate, ms) || AudioFx.analyzer.read(samples, 300, rate)
            else AudioFx.analyzer.read(samples, ms, rate))
        if (ok) {
            analyzer.compute(samples, rate, target)
            val off = fftN - scope.size
            for (i in scope.indices) scope[i] = samples[off + i]
            scopeLive = true
        } else {
            target.fill(0f)
            for (i in scope.indices) scope[i] *= 0.8f
            scopeLive = false
        }
        for (i in 0 until bars) {
            val t = target[i]
            levels[i] = if (t > levels[i]) levels[i] + (t - levels[i]) * min(1f, dt * 35f)
            else max(t, levels[i] - dt * 1.5f)
            if (levels[i] >= peaks[i]) {
                peaks[i] = levels[i]
                hold[i] = 0.45f
            } else if (hold[i] > 0f) {
                hold[i] -= dt
            } else {
                peaks[i] = max(0f, peaks[i] - dt * 0.55f)
            }
        }
    }
}

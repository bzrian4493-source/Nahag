package com.nahag.app

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * "זיהוי הקול שלי" – ליבת הזיהוי, Kotlin טהור בלי Android (נבדק ב-KwsCoreTest).
 * שמע 16kHz → מפת תדרים (mel) → מודל speech-embedding של Google (Apache-2.0, `assets/speech_embedding.tflite`)
 * → השוואה (DTW) להקלטות של המשתמש. הרעיון מ-local-wake (MIT); אצלנו מחסירים וקטור ממוצע (`MEAN`),
 * וזה העלה את הזיהוי בשקט מ-81% ל-96% מול משפטים דומים (1% הפעלות שווא, הקלטות אמיתיות של ספרות).
 */
object Kws {
    const val RATE = 16000
    /** בלוק = 80 אלפיות שנייה = 8 פריימים = וקטור אחד */
    const val BLOCK = 1280
    const val MELS = 32
    const val WINDOW = 76
    const val DIM = 96
    const val HOP = 160
    const val FFT = 512

    /** ממוצע הווקטורים על דיבור ורעש כלליים */
    private val MEAN = floatArrayOf(
        -9.575f, 17.918f, 5.577f, -0.087f, 6.166f, 25.073f, 9.756f, -5.507f,
        6.705f, 15.129f, -16.822f, -4.665f, 6.814f, -5.824f, -3.328f, 3.393f,
        1.174f, -2.124f, 2.337f, -10.858f, 5.254f, 20.424f, -12.391f, 0.675f,
        -5.782f, 10.452f, -20.658f, 5.233f, 8.074f, 3.912f, -15.541f, 12.850f,
        -23.075f, -4.485f, -7.418f, 4.687f, 29.888f, 23.151f, 0.311f, 24.028f,
        -6.445f, 4.099f, 46.972f, -18.326f, -8.720f, -7.215f, -15.968f, 4.571f,
        13.701f, -0.899f, -12.190f, 9.164f, 8.122f, -4.200f, -14.345f, -16.676f,
        -8.813f, 26.716f, -14.999f, -5.660f, 4.070f, 8.057f, 2.465f, -6.528f,
        23.147f, 15.662f, 2.010f, -11.624f, -4.783f, -6.211f, -2.312f, 16.316f,
        5.598f, -12.930f, 17.462f, -1.087f, -1.252f, -0.455f, -21.171f, -31.141f,
        6.516f, 12.707f, 16.484f, -7.453f, 11.994f, 4.261f, 2.698f, -6.272f,
        1.298f, 28.077f, 3.235f, 15.072f, 19.916f, -23.545f, 5.505f, 19.197f,
    )

    private val hann = DoubleArray(FFT) { i -> if (i in 56 until 456) 0.5 - 0.5 * cos(2 * PI * (i - 56) / 400) else 0.0 }

    /** מסנני mel בסולם Slaney, 60–3800Hz. לכל מסנן: תדר ראשון + משקלים */
    private val filters: List<Pair<Int, DoubleArray>> = run {
        fun toMel(h: Double) = if (h < 1000) h * 3 / 200 else 15 + ln(h / 1000) / (ln(6.4) / 27)
        fun toHz(m: Double) = if (m < 15) m * 200 / 3 else 1000 * exp(ln(6.4) / 27 * (m - 15))
        val lo = toMel(60.0)
        val hi = toMel(3800.0)
        val p = DoubleArray(MELS + 2) { toHz(lo + (hi - lo) * it / (MELS + 1)) }
        (0 until MELS).map { i ->
            val w = DoubleArray(FFT / 2 + 1) { k ->
                val f = k * RATE.toDouble() / FFT
                max(0.0, min((f - p[i]) / (p[i + 1] - p[i]), (p[i + 2] - f) / (p[i + 2] - p[i + 1]))) * 2 / (p[i + 2] - p[i])
            }
            val first = w.indexOfFirst { it > 0 }.coerceAtLeast(0)
            val last = w.indexOfLast { it > 0 }.coerceAtLeast(first)
            first to w.copyOfRange(first, last + 1)
        }
    }

    private val cosT = DoubleArray(FFT / 2) { cos(-2 * PI * it / FFT) }
    private val sinT = DoubleArray(FFT / 2) { sin(-2 * PI * it / FFT) }

    private fun fft(re: DoubleArray, im: DoubleArray) {
        var j = 0
        for (i in 1 until FFT) {
            var bit = FFT shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val t = re[i]; re[i] = re[j]; re[j] = t }
        }
        var len = 2
        while (len <= FFT) {
            val half = len / 2
            val step = FFT / len
            var i = 0
            while (i < FFT) {
                for (k in 0 until half) {
                    val c = cosT[k * step]
                    val s = sinT[k * step]
                    val a = i + k
                    val b = a + half
                    val xr = re[b] * c - im[b] * s
                    val xi = re[b] * s + im[b] * c
                    re[b] = re[a] - xr; im[b] = im[a] - xi
                    re[a] += xr; im[a] += xi
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** פריים אחד (512 דגימות מ-at) → 32 ערכים בדציבלים */
    fun melFrame(x: ShortArray, at: Int, out: FloatArray) {
        val re = DoubleArray(FFT) { x[at + it] * hann[it] }
        val im = DoubleArray(FFT)
        fft(re, im)
        for (m in 0 until MELS) {
            val (first, w) = filters[m]
            var s = 0.0
            for (k in w.indices) { val f = first + k; s += w[k] * (re[f] * re[f] + im[f] * im[f]) }
            out[m] = (10 * log10(max(s, 1e-10))).toFloat()
        }
    }

    /** פחות הממוצע, ובאורך 1 – כדי שמכפלה = דמיון */
    fun normalize(e: FloatArray): FloatArray {
        val r = FloatArray(DIM) { e[it] - MEAN[it] }
        var n = 0.0
        for (v in r) n += v * v
        val k = (1 / max(sqrt(n), 1e-9)).toFloat()
        for (i in r.indices) r[i] *= k
        return r
    }

    fun rms(x: ShortArray, from: Int = 0, to: Int = x.size): Double {
        if (to <= from) return 0.0
        var s = 0.0
        for (i in from until to) s += x[i].toDouble() * x[i]
        return sqrt(s / (to - from))
    }

    /** המרחק של התבנית מהקטע שמסתיים עכשיו (תחילת הקטע חופשית). 0 = זהה, 1 = אין קשר */
    fun distance(t: List<FloatArray>, live: List<FloatArray>): Double {
        val m = t.size
        if (m == 0 || live.isEmpty()) return 1.0
        var pd = DoubleArray(m) { 1e9 }
        var pl = DoubleArray(m) { 1.0 }
        for (i in live.indices) {
            val d = DoubleArray(m)
            val l = DoubleArray(m)
            for (j in 0 until m) {
                var dot = 0f
                val a = live[i]
                val b = t[j]
                for (k in 0 until DIM) dot += a[k] * b[k]
                val c = 1.0 - dot
                var bd = 0.0
                var bl = 0.0
                var best = if (j == 0) c else { bd = d[j - 1]; bl = l[j - 1]; (bd + c) / (bl + 1) }
                if (i > 0) {
                    var q = (pd[j] + c) / (pl[j] + 1)
                    if (q < best) { bd = pd[j]; bl = pl[j]; best = q }
                    if (j > 0) {
                        q = (pd[j - 1] + c) / (pl[j - 1] + 1)
                        if (q < best) { bd = pd[j - 1]; bl = pl[j - 1] }
                    }
                }
                d[j] = bd + c
                l[j] = bl + 1
            }
            pd = d
            pl = l
        }
        return pd[m - 1] / pl[m - 1]
    }

    /** גבולות הדיבור בהקלטה (דגימות), או null אם אין דיבור ברור */
    fun speechBounds(x: ShortArray): IntRange? {
        val f = 320
        val n = x.size / f
        if (n < 20) return null
        val db = DoubleArray(n) { 20 * log10(rms(x, it * f, (it + 1) * f) + 1) }
        val floor = db.sorted()[n / 10]
        val peak = db.sorted()[n - 3]
        if (peak - floor < 14) return null // רועש מדי או שקט מדי
        val th = max(floor + 8, peak - 28)
        // הקטע שמכיל את השיא; הפסקה של עד 0.3 שנייה ("היי… עוזי") נשארת בפנים
        val top = db.indices.maxByOrNull { db[it] } ?: return null
        var a = top
        var b = top
        var gap = 0
        var i = top
        while (i > 0 && gap <= 15) { i--; if (db[i] > th) { a = i; gap = 0 } else gap++ }
        gap = 0
        i = top
        while (i < n - 1 && gap <= 15) { i++; if (db[i] > th) { b = i; gap = 0 } else gap++ }
        return a * f until (b + 1) * f
    }

    /** למה ההקלטה לא מתאימה, או null אם היא טובה */
    fun problem(x: ShortArray): String? {
        val b = speechBounds(x) ?: return "לא שמעתי ברור. דבר קרוב לטלפון, במקום שקט"
        val sec = (b.last - b.first) / RATE.toDouble()
        return when {
            sec < 0.35 -> "קצר מדי. אמור \"היי עוזי\" בקצב רגיל"
            sec > 1.7 -> "ארוך מדי. אמור רק \"היי עוזי\""
            b.last > x.size - 480 -> "נחתך בסוף. דבר מיד אחרי הלחיצה"
            else -> null
        }
    }

    /** הקלטה → תבנית */
    fun template(x: ShortArray, embed: (FloatArray) -> FloatArray): List<FloatArray>? {
        val b = speechBounds(x) ?: return null
        val len = b.last + 1 - b.first
        // רעש זעיר משני הצדדים במקום אפסים, כמו חדר שקט
        val rnd = java.util.Random(7)
        val y = ShortArray(RATE + len + RATE) { i ->
            val k = i - RATE
            if (k in 0 until len) x[b.first + k] else (rnd.nextGaussian() * 8).toInt().toShort()
        }
        val s = KwsStream(embed, gate = false)
        val from = RATE + RATE / 5
        val to = RATE + len + RATE * 24 / 100
        val out = ArrayList<FloatArray>()
        var at = 0
        while (at + BLOCK <= y.size) {
            val e = s.push(y.copyOfRange(at, at + BLOCK))
            at += BLOCK
            if (e != null && at in from..to) out.add(e)
        }
        return out.takeIf { it.size >= 3 }
    }

    /** ממוצע שתי ההקלטות הכי דומות – הקלטה אחת מוצלחת במקרה לא מספיקה */
    fun score(templates: List<List<FloatArray>>, live: List<FloatArray>): Double {
        val d = templates.map { distance(it, live) }.sorted()
        return when (d.size) { 0 -> 1.0; 1 -> d[0]; else -> (d[0] + d[1]) / 2 }
    }

    /** עד כמה הקלטה חדשה דומה לקודמות (להקלטה שנאמרה אחרת) */
    fun consistency(t: List<FloatArray>, others: List<List<FloatArray>>): Double =
        others.map { min(distance(it, t), distance(t, it)) }.sorted().take(2).let { if (it.isEmpty()) 0.0 else it.average() }

    /** רגישות 0 נמוכה / 1 רגילה / 2 גבוהה. בלי אימות בזיהוי דיבור – מחמירים */
    fun threshold(sensitivity: Int, verified: Boolean): Double = when (sensitivity) {
        0 -> if (verified) 0.36 else 0.28
        2 -> if (verified) 0.47 else 0.38
        else -> if (verified) 0.42 else 0.33
    }
}

/**
 * מקבל בלוקים של 80ms. מחזיר וקטור מנורמל, או null כששקט (gate) / עוד אין מספיק שמע.
 * בשקט מחשבים רק את מפת התדרים – המודל (החלק היקר) ישן, וזה עיקר החיסכון בסוללה.
 */
class KwsStream(private val embed: (FloatArray) -> FloatArray, private val gate: Boolean = true) {
    private val tail = Kws.FFT - Kws.HOP
    private val buf = ShortArray(tail + Kws.BLOCK)
    private var first = true
    private val mel = Array(Kws.WINDOW) { FloatArray(Kws.MELS) }
    private var frames = 0
    private var pos = 0
    private var floor = 200.0
    private var quiet = 99
    /** הווקטורים האחרונים (עד 2.4 שניות), מתאפס בשקט */
    val recent = ArrayDeque<FloatArray>()
    /** כמה בלוקים רצופים של שקט */
    val quietBlocks: Int get() = quiet

    fun reset() {
        recent.clear()
        quiet = 99
    }

    fun push(block: ShortArray): FloatArray? {
        require(block.size == Kws.BLOCK)
        System.arraycopy(buf, Kws.BLOCK, buf, 0, tail)
        System.arraycopy(block, 0, buf, tail, Kws.BLOCK)
        // הבלוק הראשון: עוד אין "זנב" – מתחילים מהפריים הראשון המלא
        val n = Kws.BLOCK / Kws.HOP
        val skip = if (first) (tail + Kws.HOP - 1) / Kws.HOP else 0
        first = false
        for (i in skip until n) {
            Kws.melFrame(buf, i * Kws.HOP, mel[pos])
            pos = (pos + 1) % Kws.WINDOW
            frames++
        }
        val r = Kws.rms(block)
        floor = if (r < floor) max(r, 4.0) else min(floor * 1.012, r)
        if (r > floor * 1.8 && r > 25) quiet = 0 else quiet = min(quiet + 1, 9999)
        if (frames < Kws.WINDOW) return null
        if (gate && quiet > 12) {
            recent.clear()
            return null
        }
        var top = -1e9f
        for (f in mel) for (v in f) if (v > top) top = v
        val w = FloatArray(Kws.WINDOW * Kws.MELS)
        for (i in 0 until Kws.WINDOW) {
            val f = mel[(pos + i) % Kws.WINDOW]
            for (k in 0 until Kws.MELS) w[i * Kws.MELS + k] = max(f[k], top - 80f) / 10f + 2f
        }
        val e = Kws.normalize(embed(w))
        recent.addLast(e)
        while (recent.size > 30) recent.removeFirst()
        return e
    }
}

package de.y2k.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

/** Farbkontext: nur Haupt- und Zweitfarbe (plus helle/dunkle Abstufungen). */
class VC {
    var vc = 0; var v2 = 0; var pk = 0; var lvc = 0; var lv2 = 0; var bg = 0; var small = false
    /** Aktivität der Musik 0..1 (geglättet), fällt bei Stopp auf 0 */
    var act = 0f
    fun g(t: Float) = Col.mix(vc, v2, t)
    /** Grundbewegung: läuft mit der Musik, bei Stille ruhiges Weiterdriften */
    fun mv(base: Float) = base * (IDLE + (1 - IDLE) * act)
    companion object { const val IDLE = .15f }
}

fun band(a: Audio, f: Float): Float { val x = clamp01(f) * 31; val i = x.toInt(); val r = x - i; return a.b[i] * (1 - r) + a.b[min(31, i + 1)] * r }
private fun rnd() = Random.nextFloat()
private const val TAU = (2 * PI).toFloat()

abstract class Vis {
    private var lb = -1
    protected var inited = false
    protected var t = 0f
    fun beatEdge(a: Audio): Boolean { val e = lb >= 0 && lb != a.beatN; lb = a.beatN; return e }
    abstract fun draw(p: Pix, a: Audio, c: VC)
}

object Viz {
    private val LIST: List<Pair<String, () -> Vis>> = listOf(
        "Balken" to { Bars(false) }, "Spiegel" to { Bars(true) }, "Punktmatrix" to { DotMatrix() }, "Oszilloskop" to { Scope() },
        "Wasserfall" to { Waterfall() }, "VU-Nadeln" to { VuNeedles() }, "LED-Pegel" to { LedMeter() }, "Pixel-Flammen" to { Flames() },
        "Warp" to { Warp() }, "Lissajous" to { Lissajous() }, "Plasma" to { Plasma() }, "Tunnel" to { Tunnel() },
        // Classic: 12 Visualizer. Die übrigen 12 (Delfine, Quallen, Nachtfahrt, Synth-Skyline, Galaxie, Orbit, Polyeder,
        // Lava-Lampe, Zellen, Kaleidoskop, DNA-Helix, Pixel-Regen) gibt es in der Vollversion P-HR-X1 auf Google Play.
    )
    val NAMES = LIST.map { it.first }
    private val EN = mapOf("Balken" to "Bars", "Spiegel" to "Mirror", "Punktmatrix" to "Dot Matrix", "Oszilloskop" to "Oscilloscope",
        "Wasserfall" to "Waterfall", "VU-Nadeln" to "VU Needles", "LED-Pegel" to "LED Meter", "Pixel-Flammen" to "Pixel Flames",
        "Plasma" to "Plasma", "Tunnel" to "Tunnel")
    fun label(i: Int) = NAMES[i.coerceIn(0, NAMES.size - 1)].let { if (Lang.en) EN[it] ?: it else it }
    fun labels() = NAMES.indices.map { label(it) }
    fun create(i: Int): Vis = LIST[i.coerceIn(0, LIST.size - 1)].second()
}

/* ---------------- klassische ---------------- */
class Bars(private val mirror: Boolean) : Vis() {
    private var pk = FloatArray(0)
    override fun draw(p: Pix, a: Audio, c: VC) {
        val W = p.w; val H = p.h; p.clear(c.bg)
        val n = if (c.small) 33 else 36; val bw = W / n; val off = (W - n * bw) / 2
        if (pk.size != n) pk = FloatArray(n)
        for (i in 0 until n) {
            val v = band(a, i / (n - 1f)); val x0 = off + i * bw
            if (!mirror) {
                val h = (v * (H - 1)).roundToInt()
                for (k in 0 until H) {
                    if (if (c.small) k % 2 == 1 else k % 3 == 2) continue
                    val on = k < h; val col = if (on) (if (k > (H - 1) * .8f) c.pk else c.g(k / (H - 1f))) else c.vc
                    for (x in x0 until x0 + bw - 1) p.set(x, H - 1 - k, col, if (on) 1f else .07f)
                }
                pk[i] = max(pk[i] - (if (c.small) .03f else .012f), v)
                val py = H - 1 - (pk[i] * (H - 1)).roundToInt(); for (x in x0 until x0 + bw - 1) p.set(x, py, c.pk)
            } else {
                val cy = (H - 1) / 2f; val h = (v * H / 2).roundToInt()
                for (k in 0..h) {
                    if (!c.small && k % 3 == 2) continue
                    val s = 1 - k / (H / 2f) * .35f; val col = if (k > H / 2f * .8f) c.pk else c.g(k / (H / 2f))
                    for (x in x0 until x0 + bw - 1) { p.set(x, floor(cy - k).toInt(), col, s); p.set(x, ceil(cy + k).toInt(), col, s) }
                }
            }
        }
    }
}

class DotMatrix : Vis() {
    override fun draw(p: Pix, a: Audio, c: VC) {
        val W = p.w; val H = p.h; p.clear(c.bg)
        var x = 0
        while (x < W) { val v = band(a, x / (W - 1f)); var y = H - 1
            while (y >= 0) { val l = (H - 1 - y) / (H - 1f); val on = l <= v; p.set(x, y, if (on) (if (l > .8f) c.pk else c.g(l)) else c.vc, if (on) 1f else .1f); y -= 2 }
            x += 2 }
    }
}

class Scope : Vis() {
    override fun draw(p: Pix, a: Audio, c: VC) {
        val W = p.w; val H = p.h
        if (!inited) { p.clear(c.bg); inited = true }
        p.fade(if (c.small) .3f else .55f, c.bg)
        if (!c.small) {
            for (x in 0 until W step 12) for (y in 0 until H step 2) p.set(x, y, c.vc, .1f)
            for (y in 7 until H step 12) for (x in 0 until W step 2) p.set(x, y, c.vc, .1f)
        }
        val cy = (H - 1) / 2f; var px0 = 0f; var py0 = 0f
        for (j in 0 until 128) { val x = j / 127f * (W - 1); val y = cy - a.w[j] * (H / 2f - 1); if (j > 0) p.line(px0, py0, x, y, c.g(j / 127f)); px0 = x; py0 = y }
    }
}

class Waterfall : Vis() {
    override fun draw(p: Pix, a: Audio, c: VC) {
        if (!inited) { p.clear(c.bg); inited = true }
        p.shiftUp()
        for (x in 0 until p.w) { val v = band(a, x / (p.w - 1f)); p.set(x, p.h - 1, if (v > .85f) c.pk else c.g(min(1f, v * 1.2f)), if (v < .08f) .04f else v.pow(1.1f)) }
    }
}

class VuNeedles : Vis() {
    private val n = FloatArray(2)
    override fun draw(p: Pix, a: Audio, c: VC) {
        val W = p.w; val H = p.h; p.clear(c.bg)
        floatArrayOf(a.L, a.R).forEachIndexed { m, lv ->
            n[m] += (lv - n[m]) * .25f
            if (c.small) {
                val w = W / 2 - 4; val x0 = if (m == 1) W - w else 0
                for (k in 0 until w step 2) { val f = k / (w - 1f); p.set(x0 + k, H - 2, if (f > .78f) c.pk else c.g(f), .8f); if (k % 10 == 0) p.set(x0 + k, H - 3, c.vc, .6f) }
                val xn = x0 + n[m] * (w - 1)
                p.line(x0 + w / 2f + (xn - x0 - w / 2f) * .25f, H + 2f, xn, 0f, c.lv2)
                return@forEachIndexed
            }
            val cx = (W * (if (m == 1) .75f else .25f)).roundToInt(); val py = H - 12; val R = 44f; val x0 = cx - 34; val x1 = cx + 34
            for (x in x0..x1) { p.set(x, 30, c.vc, .3f); p.set(x, H - 4, c.vc, .3f) }
            for (y in 30..H - 4) { p.set(x0, y, c.vc, .3f); p.set(x1, y, c.vc, .3f) }
            var d = -40f
            while (d <= 40f) { val r = d * PI.toFloat() / 180; p.set(cx + sin(r) * R, py - cos(r) * R, if (d > 18) c.pk else c.g((d + 40) / 58), .85f); d += .4f }
            for (dd in -40..40 step 10) { val r = dd * PI.toFloat() / 180
                p.line(cx + sin(r) * (R - 4), py - cos(r) * (R - 4), cx + sin(r) * (R - 1), py - cos(r) * (R - 1), if (dd > 18) c.pk else c.vc, .9f) }
            val na = (-40 + n[m] * 80) * PI.toFloat() / 180
            p.line(cx.toFloat(), py.toFloat(), cx + sin(na) * (R - 3), py - cos(na) * (R - 3), c.lv2)
            p.set(cx, py, c.pk); p.set(cx + 1, py, c.pk)
            p.text(if (m == 1) "R" else "L", cx - 2, 21, 1, c.vc, .8f); p.text("VU", cx - 5, py - 20, 1, c.v2, .5f)
        }
    }
}

class LedMeter : Vis() {
    private val pk = FloatArray(2)
    override fun draw(p: Pix, a: Audio, c: VC) {
        val W = p.w; p.clear(c.bg)
        val x0 = if (c.small) 0 else 12; val segs = (W - x0) / 3
        floatArrayOf(a.L, a.R).forEachIndexed { ch, lv ->
            pk[ch] = max(pk[ch] - .008f, lv)
            val y0 = if (c.small) (if (ch == 1) 8 else 1) else (if (ch == 1) 64 else 30); val hh = if (c.small) 6 else 16
            val pkS = (pk[ch] * (segs - 1)).roundToInt()
            for (k in 0 until segs) { val f = k / (segs - 1f); val on = f <= lv || k == pkS; val col = if (f > .8f) c.pk else c.g(f / .8f)
                for (y in y0 until y0 + hh) { p.set(x0 + k * 3, y, col, if (on) 1f else .1f); p.set(x0 + k * 3 + 1, y, col, if (on) 1f else .1f) } }
            if (!c.small) p.text(if (ch == 1) "R" else "L", 2, y0 + 5, 1, c.vc, .8f)
        }
        if (!c.small) listOf("-30" to 0f, "-20" to .25f, "-10" to .5f, "-5" to .65f, "0" to .8f, "+3" to .95f).forEach { (s, f) ->
            p.text(s, (x0 + f * (segs - 1) * 3 - Font.width(s) / 2f).roundToInt(), 52, 1, if (f >= .8f) c.pk else c.g(f), .6f) }
    }
}

class Flames : Vis() {
    private var h = FloatArray(0)
    override fun draw(p: Pix, a: Audio, c: VC) {
        val W = p.w; val H = p.h
        if (h.size != W * (H + 2)) h = FloatArray(W * (H + 2))
        val dec = if (c.small) .05f else .012f
        for (x in 0 until W) { val v = band(a, x / (W - 1f)) * 1.25f; h[(H + 1) * W + x] = v * (.6f + .8f * rnd()); h[H * W + x] = v * (.6f + .8f * rnd()) }
        for (y in 0 until H) for (x in 0 until W) {
            val l = h[(y + 1) * W + max(0, x - 1)]; val m = h[(y + 1) * W + x]; val r = h[(y + 1) * W + min(W - 1, x + 1)]; val b = h[(y + 2) * W + x]
            h[y * W + x] = max(0f, (l + m + r + b) / 4.04f - dec)
        }
        for (y in 0 until H) for (x in 0 until W) { val v = h[y * W + x]
            when { v < .04f -> p.set(x, y, c.bg); v < .35f -> p.set(x, y, c.v2, v * 2.8f); v < .75f -> p.set(x, y, Col.mix(c.v2, c.vc, (v - .35f) / .4f)); else -> p.set(x, y, Col.mix(c.vc, c.lvc, min(1f, (v - .75f) * 3))) } }
    }
}

class Warp : Vis() {
    private class S(var x: Float, var y: Float, var z: Float)
    private val stars = List(90) { S(rnd() * 2 - 1, rnd() * 2 - 1, rnd()) }
    override fun draw(p: Pix, a: Audio, c: VC) {
        if (!inited) { p.clear(c.bg); inited = true }
        p.fade(.5f, c.bg)
        val bass = band(a, .02f); val sp = c.mv(.008f) + bass * .05f; val cx = p.w / 2f; val cy = p.h / 2f
        val kx = if (c.small) 60f else 26f; val ky = if (c.small) 5f else 26f
        stars.forEach { s ->
            val x0 = cx + s.x / s.z * kx; val y0 = cy + s.y / s.z * ky; s.z -= sp
            if (s.z <= .03f) { s.x = rnd() * 2 - 1; s.y = rnd() * 2 - 1; s.z = 1f; return@forEach }
            p.line(x0, y0, cx + s.x / s.z * kx, cy + s.y / s.z * ky, c.g(1 - s.z), min(1f, 1.2f - s.z))
        }
    }
}

/** Streifensonne am Horizont (cx, hz = Mittelpunkt unten) */
private fun sun(p: Pix, c: VC, cx: Float, hz: Int, r: Int, t: Float) {
    for (y in hz - r..hz) for (x in (cx - r).toInt()..(cx + r).toInt()) {
        if (hypot(x - cx, (y - hz).toFloat()) > r) continue
        val band = ((hz - y) + (t * 3).toInt()) % 5
        if (band == 0 && y > hz - r * .65f) continue
        p.set(x, y, Col.mix(c.v2, c.vc, (hz - y) / r.toFloat()), .95f)
    }
}
/** Bergkamm aus dem Spektrum – nur die Linie, keine Füllung (Sonne bleibt sichtbar) */
private fun ridge(p: Pix, a: Audio, c: VC, hz: Int, maxH: Float, sunR: Int = 0) {
    var py = hz.toFloat(); val cx = p.w / 2f
    for (x in 0 until p.w) { val v = band(a, abs(x - cx) / cx * .9f); val y = hz - (v * maxH + 1)
        val behindSun = sunR > 0 && abs(x - cx) <= sunR + 1   // Sonne bleibt immer frei
        if (x > 0 && !behindSun) p.line(x - 1f, py, x.toFloat(), y, c.vc, 1f); py = y }
}

private val CAR = listOf(
    "...........################...........", "..........#wwwwwwwwwwwwwwww#..........", ".........#wwwwwwwwwwwwwwwwww#.........", "........#wwwwwwwwwwwwwwwwwwww#........", ".......########################.......", "....##############################....", "..##################################..", ".####################################.", "#LLLLLLLLL##################LLLLLLLLL#", "#LLLLLLLLL##################LLLLLLLLL#", "#############PPPPPPPPPPPP#############", "######################################", ".####################################.", "..TTTTTT......................TTTTTT..", "..TTTTTT......................TTTTTT..")
private val CAR_S = listOf("...######...", "..#wwwwww#..", ".##########.", "#LL######LL#", ".TT......TT.")
class Lissajous : Vis() {
    private var ph = 0f
    override fun draw(p: Pix, a: Audio, c: VC) {
        if (!inited) { p.clear(c.bg); inited = true }
        p.fade(.55f, c.bg); ph += c.mv(.03f) + band(a, .5f) * .05f
        val cx = p.w / 2f; val cy = p.h / 2f; val aL = .3f + a.L * .7f; val aR = .3f + a.R * .7f
        val jit = band(a, .9f) * (if (c.small) 1 else 4); val rx = p.w / 2f - (if (c.small) 4 else 6); val ry = p.h / 2f - (if (c.small) 1 else 6)
        var x0 = 0f; var y0 = 0f
        for (j in 0..240) { val th = j / 240f * TAU; val x = cx + sin(3 * th + ph) * aL * rx; val y = cy + sin(2 * th) * aR * ry + (rnd() - .5f) * jit
            if (j > 0) p.line(x0, y0, x, y, c.g(j / 240f)); x0 = x; y0 = y }
    }
}

/* ---------------- abgespacet ---------------- */
/* ---------- Delfin-Modell „Pixel-Ikone“: Umriss in Längeneinheiten (u = 0 Fluke … 1 Schnauzenspitze, y nach unten),
   in halber Auflösung auf einem festen 2-px-Gitter gerastert ---------- */
private fun curve(k: Array<FloatArray>): (Float) -> Float = { u ->
    if (u <= k[0][0]) k[0][1] else {
        var r = k[k.size - 1][1]
        for (i in 1 until k.size) if (u <= k[i][0]) { val t = (u - k[i - 1][0]) / (k[i][0] - k[i - 1][0]); val s = (1 - cos(t * PI.toFloat())) / 2; r = k[i - 1][1] + (k[i][1] - k[i - 1][1]) * s; break }
        r }
}
private fun pts(vararg v: Float) = Array(v.size / 2) { floatArrayOf(v[it * 2], v[it * 2 + 1]) }
private fun inPoly(x: Float, y: Float, p: Array<FloatArray>): Boolean {
    var c = false; var j = p.size - 1
    for (i in p.indices) { val xi = p[i][0]; val yi = p[i][1]; val xj = p[j][0]; val yj = p[j][1]
        if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) c = !c; j = i }
    return c
}
private val D_TOP = curve(pts(0f, -.012f, .06f, -.016f, .2f, -.045f, .35f, -.095f, .5f, -.125f, .65f, -.125f, .76f, -.112f, .83f, -.095f, .87f, -.075f, .895f, -.045f, .905f, -.028f, 1f, -.02f))
private val D_BOT = curve(pts(0f, .012f, .06f, .016f, .22f, .05f, .38f, .1f, .52f, .12f, .66f, .11f, .78f, .085f, .86f, .055f, .9f, .03f, .92f, .022f, 1f, .012f))
private val D_FIN = pts(.6f, -.115f, .58f, -.16f, .55f, -.2f, .51f, -.235f, .46f, -.262f, .42f, -.272f, .44f, -.25f, .46f, -.22f, .47f, -.18f, .47f, -.14f, .46f, -.105f)
private val D_PEC = pts(.75f, .085f, .72f, .13f, .68f, .17f, .64f, .195f, .61f, .205f, .635f, .17f, .665f, .13f, .69f, .095f)
private val D_FLUKE = pts(.08f, -.014f, .03f, -.032f, -.01f, -.06f, -.06f, -.088f, -.085f, -.082f, -.055f, -.045f, -.035f, -.012f, -.035f, .012f, -.055f, .045f, -.085f, .082f, -.06f, .088f, -.01f, .06f, .03f, .032f, .08f, .014f)
/** 0 nichts, 1 Körper, 2 Brustflosse, 3 Auge */
private fun dPart(u: Float, y0: Float, flap: Float): Int {
    val y = y0 - flap * min(1.3f, max(0f, .3f - u) / .3f) * .045f   // Schwanzstiel biegt sich beim Schlag
    if (inPoly(u, y, D_FLUKE)) return 1
    if (u < 0 || u > 1) return 0
    if (hypot(u - .83f, (y + .03f) * 1.4f) < .015f) return 3
    if (y >= D_TOP(u) && y <= D_BOT(u)) return 1
    if (inPoly(u, y, D_FIN)) return 1
    if (inPoly(u, y, D_PEC)) return 2
    return 0
}
/** Delfin zeichnen: x0 = Fluke-Ansatz links, yc = Mittellinie, L = Länge in Pixeln, wy = Wasserlinie (darunter gedämpft) */
private fun dolphin(p: Pix, x0: Float, yc: Float, L: Float, ang: Float, flap: Float, c: VC, wy: Float, al: Float = 1f) {
    val ca = cos(ang); val sa = sin(ang); val R = L * .75f; val cx = x0 + L / 2
    var gy = (floor((yc - R) / 2) * 2).toInt()
    while (gy <= yc + R) {
        var gx = (floor((cx - R) / 2) * 2).toInt()
        while (gx <= cx + R) {
            val dx = gx + 1 - cx; val dy = gy + 1 - yc
            val u = (dx * ca + dy * sa) / L + .5f; val y = (-dx * sa + dy * ca) / L
            val k = dPart(u, y, flap)
            if (k != 0) {
                val rel = (y - D_TOP(u)) / max(.001f, D_BOT(u) - D_TOP(u))
                val col = when { k == 3 -> if (L >= 44) c.bg else c.vc; k == 2 -> Col.mix(c.vc, c.v2, .5f)
                    rel > .58f && u > .18f && u <= 1f -> Col.mix(c.vc, c.v2, clamp01((rel - .58f) * 6)); else -> c.vc }
                for (a in 0..1) for (b in 0..1) { val Y = gy + a; p.set(gx + b, Y, col, al * (if (Y > wy) .32f else 1f)) }
            }
            gx += 2 }
        gy += 2 }
}

class Plasma : Vis() {
    override fun draw(p: Pix, a: Audio, c: VC) {
        val bass = band(a, .03f); t += c.mv(.04f) + bass * .16f
        val cx = p.w / 2f; val cy = p.h / 2f; val e = .35f + .65f * min(1f, bass * 1.3f); val fy = if (c.small) 3f else 1f
        for (y in 0 until p.h) for (x in 0 until p.w) {
            val v = (sin(x * .16f + t) + sin(y * fy * .13f + t * 1.3f) + sin((x + y * fy) * .09f + t * .7f) + sin(hypot(x - cx, (y - cy) * fy) * .17f - t * 2) + 4) / 8
            val q = floor(v * 4 + dith(x, y) + .5f).coerceIn(0f, 4f) / 4
            p.set(x, y, c.g(q), (.25f + .75f * q) * e)
        }
    }
}

class Tunnel : Vis() {
    override fun draw(p: Pix, a: Audio, c: VC) {
        t += c.mv(.03f) + band(a, .03f) * .12f
        val cx = p.w / 2f; val cy = p.h / 2f; val ky = if (c.small) 5f else 1f
        for (y in 0 until p.h) for (x in 0 until p.w) {
            val dx = x - cx; val dy = (y - cy) * ky; val r = hypot(dx, dy) + .01f; val u = 40 / r + t
            val an = atan2(dy, dx) / TAU * 12 + t * .15f
            val fog = min(1f, r / (if (c.small) 45f else 35f))
            if ((floor(u * 2).toInt() + floor(an).toInt()) and 1 == 1) p.set(x, y, c.g(frac(u)), fog) else p.set(x, y, c.vc, .05f * fog)
        }
    }
}

package com.matvaughn.weatherwall

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * A small CPU particle system standing in for QtQuick.Particles: emitters,
 * trail emitters (particles that shed particles), gravity, friction and
 * Qt's default fade in/out. Drawn as point sprites (see Renderer).
 * Positions and sizes are in surface pixels.
 */
class Particles(private val cap: Int = 32000) {
    object Shape { const val GLOW = 0f; const val RAIN = 1f; const val SNOW = 2f; const val SMOKE = 3f }

    class Trail(
        val group: Int, val rate: Float, val life: Float, val lifeVar: Float,
        val size: Float, val sizeVar: Float, val endSize: Float,
        val angle: Float, val angleVar: Float, val mag: Float, val magVar: Float, val max: Int,
    )

    class Group(
        val r: Float, val g: Float, val b: Float,
        val colorVar: Float = 0f, val alpha: Float = 1f, val alphaVar: Float = 0f,
        val shape: Float = Shape.GLOW,
        var gravity: Float = 0f, val friction: Float = 0f,
        var trail: Trail? = null, val fade: Boolean = true,
        val autoRotate: Boolean = false, val wander: Float = 0f, val rotationVar: Float = 0f,
    ) {
        var alive = 0
    }

    val groups = ArrayList<Group>()
    fun add(g: Group): Int { groups.add(g); return groups.size - 1 }

    private val x = FloatArray(cap); private val y = FloatArray(cap)
    private val vx = FloatArray(cap); private val vy = FloatArray(cap)
    private val ax = FloatArray(cap); private val ay = FloatArray(cap)
    private val age = FloatArray(cap); private val life = FloatArray(cap)
    private val s0 = FloatArray(cap); private val s1 = FloatArray(cap)
    private val cr = FloatArray(cap); private val cg = FloatArray(cap); private val cb = FloatArray(cap); private val ca = FloatArray(cap)
    private val grp = IntArray(cap); private val acc = FloatArray(cap); private val rot = FloatArray(cap)
    var count = 0; private set

    private fun vary(v: Float) = if (v == 0f) 0f else (Random.nextFloat() * 2 - 1) * v

    /** Emit one particle. Sizes are diameters; life in seconds. */
    fun emit(group: Int, px: Float, py: Float, pvx: Float, pvy: Float, lifeS: Float, size: Float, endSize: Float,
             accX: Float = 0f, accY: Float = 0f) {
        if (count >= cap || lifeS <= 0f) return
        val g = groups[group]
        val i = count++
        x[i] = px; y[i] = py; vx[i] = pvx; vy[i] = pvy; ax[i] = accX; ay[i] = accY
        age[i] = 0f; life[i] = lifeS; s0[i] = max(0f, size); s1[i] = max(0f, endSize)
        cr[i] = (g.r + vary(g.colorVar)).coerceIn(0f, 1f)
        cg[i] = (g.g + vary(g.colorVar)).coerceIn(0f, 1f)
        cb[i] = (g.b + vary(g.colorVar)).coerceIn(0f, 1f)
        ca[i] = (g.alpha + vary(g.alphaVar)).coerceIn(0f, 1f)
        grp[i] = group; acc[i] = Random.nextFloat(); rot[i] = vary(g.rotationVar) * (PI.toFloat() / 180f)
        g.alive++
    }

    /** Emit n with Qt-style variation: angle (degrees, 0 = right, 90 = down) and magnitude. */
    fun burst(group: Int, n: Int, px: Float, py: Float, life: Float, lifeVar: Float, size: Float, sizeVar: Float,
              endSize: Float, angle: Float, angleVar: Float, mag: Float, magVar: Float,
              baseVx: Float = 0f, baseVy: Float = 0f, accX: Float = 0f, accY: Float = 0f) {
        for (k in 0 until n) {
            val a = (angle + vary(angleVar)) * (PI.toFloat() / 180f)
            val m = mag + vary(magVar)
            val s = size + vary(sizeVar)
            emit(group, px, py, baseVx + cos(a) * m, baseVy + sin(a) * m, life + vary(lifeVar), s,
                if (endSize < 0) s else endSize, accX, accY)
        }
    }

    /** Adjust the particle just emitted. */
    fun tintLast(rgb: FloatArray) {
        if (count == 0) return
        val i = count - 1
        cr[i] *= rgb[0]; cg[i] *= rgb[1]; cb[i] *= rgb[2]
    }
    fun setLastAlpha(a: Float) { if (count > 0) ca[count - 1] = a }

    fun clear() { count = 0; for (g in groups) g.alive = 0 }

    fun update(dt: Float) {
        if (count == 0 || dt <= 0f) return
        var i = 0
        val n0 = count
        // trails first, from the particles alive at the start of the step
        for (k in 0 until n0) {
            val g = groups[grp[k]]
            val t = g.trail ?: continue
            if (age[k] >= life[k]) continue
            acc[k] += t.rate * dt
            val tg = groups[t.group]
            while (acc[k] >= 1f) {
                acc[k] -= 1f
                if (tg.alive >= t.max) { acc[k] = 0f; break }
                val a = (t.angle + vary(t.angleVar)) * (PI.toFloat() / 180f)
                val m = t.mag + vary(t.magVar)
                val s = t.size + vary(t.sizeVar)
                emit(t.group, x[k], y[k], cos(a) * m, sin(a) * m, t.life + vary(t.lifeVar), s, t.endSize)
            }
        }
        while (i < count) {
            age[i] += dt
            val g = groups[grp[i]]
            if (age[i] >= life[i]) {
                g.alive--
                val last = --count
                if (i != last) move(last, i)
                continue
            }
            if (g.friction > 0f) {
                val f = max(0f, 1f - g.friction * dt)
                vx[i] *= f; vy[i] *= f
            }
            vx[i] += ax[i] * dt
            vy[i] += (ay[i] + g.gravity) * dt
            x[i] += vx[i] * dt
            y[i] += vy[i] * dt
            if (g.wander > 0f) x[i] += cos(age[i] * 0.9f + acc[i] * 6.28f) * g.wander * dt
            i++
        }
    }

    private fun move(from: Int, to: Int) {
        x[to] = x[from]; y[to] = y[from]; vx[to] = vx[from]; vy[to] = vy[from]; ax[to] = ax[from]; ay[to] = ay[from]
        age[to] = age[from]; life[to] = life[from]; s0[to] = s0[from]; s1[to] = s1[from]
        cr[to] = cr[from]; cg[to] = cg[from]; cb[to] = cb[from]; ca[to] = ca[from]
        grp[to] = grp[from]; acc[to] = acc[from]; rot[to] = rot[from]
    }

    // ── Vertex data: x, y, size, r, g, b, a, shape, angle ──
    val stride = 9
    private var buf: FloatBuffer = ByteBuffer.allocateDirect(cap * stride * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val tmp = FloatArray(cap * stride)

    /** Fill and return the vertex buffer; [groupFilter] picks which groups to draw. */
    fun vertices(groupFilter: (Int) -> Boolean = { true }): Pair<FloatBuffer, Int> {
        var n = 0
        var o = 0
        for (i in 0 until count) {
            if (!groupFilter(grp[i])) continue
            val g = groups[grp[i]]
            val t = age[i] / life[i]
            // Qt ImageParticle's default Fade: in over the first 10 %, out over the last 25 %
            val fade = if (g.fade) min(min(t * 10f, 1f), 1f - ((t - 0.75f) * 4f).coerceIn(0f, 1f)) else 1f
            val a = ca[i] * fade
            if (a <= 0.001f) continue
            tmp[o++] = x[i]; tmp[o++] = y[i]
            tmp[o++] = s0[i] + (s1[i] - s0[i]) * t
            tmp[o++] = cr[i]; tmp[o++] = cg[i]; tmp[o++] = cb[i]; tmp[o++] = a
            tmp[o++] = g.shape
            tmp[o++] = if (g.autoRotate) atan2(vy[i], vx[i]) else rot[i]
            n++
        }
        buf.clear(); buf.put(tmp, 0, o); buf.flip()
        return buf to n
    }
}

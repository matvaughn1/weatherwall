package com.matvaughn.weatherwall

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Draws the scene with OpenGL ES 3, mirroring main.qml's layer order:
 * sky + clouds (drawn scene, or the live sky behind photos), the two
 * cross-fading photo layers, fireworks, village, rain/snow, lightning flash,
 * patio, rain on the glass and the readout. All GL calls happen on the
 * render thread; image decoding happens on Net.io.
 */
class Renderer(private val context: Context, private val scene: Scene) {
    private val TAG = "weatherwall"
    private val assets = context.assets

    // ── programs ──
    private class Program(val id: Int) {
        private val locs = HashMap<String, Int>()
        fun loc(name: String) = locs.getOrPut(name) { glGetUniformLocation(id, name) }
        fun f(name: String, v: Double) = f(name, v.toFloat())
        fun f(name: String, v: Float) { val l = loc("ubuf.$name"); if (l >= 0) glUniform1f(l, v) }
        fun v2(name: String, x: Float, y: Float) { val l = loc("ubuf.$name"); if (l >= 0) glUniform2f(l, x, y) }
        fun v3(name: String, v: V3) { val l = loc("ubuf.$name"); if (l >= 0) glUniform3f(l, v.x, v.y, v.z) }
        fun v3(name: String, a: FloatArray) { val l = loc("ubuf.$name"); if (l >= 0) glUniform3f(l, a[0], a[1], a[2]) }
        fun raw1f(name: String, v: Float) { val l = loc(name); if (l >= 0) glUniform1f(l, v) }
        fun tex(name: String, unit: Int, tex: Int) {
            val l = loc(name); if (l < 0) return
            glActiveTexture(GL_TEXTURE0 + unit); glBindTexture(GL_TEXTURE_2D, tex); glUniform1i(l, unit)
        }
    }

    private val effectVs = """#version 300 es
        layout(location = 0) in vec2 pos;
        uniform float flipY;
        out vec2 qt_TexCoord0;
        void main() {
            qt_TexCoord0 = vec2(pos.x * 0.5 + 0.5, 0.5 - 0.5 * pos.y * flipY);
            gl_Position = vec4(pos, 0.0, 1.0);
        }"""

    private val copyFs = """#version 300 es
        precision highp float;
        in vec2 qt_TexCoord0;
        uniform sampler2D src;
        uniform float opacity;
        out vec4 fragColor;
        void main() { fragColor = texture(src, qt_TexCoord0) * opacity; }"""

    private val solidFs = """#version 300 es
        precision mediump float;
        uniform vec4 colour;
        out vec4 fragColor;
        void main() { fragColor = colour; }"""

    // point sprites: glow dot, rain streak, snow flake, smoke puff
    private val particleVs = """#version 300 es
        layout(location = 0) in vec2 pos;
        layout(location = 1) in float size;
        layout(location = 2) in vec4 colour;
        layout(location = 3) in float shape;
        layout(location = 4) in float angle;
        uniform vec2 res;
        uniform float flipY;
        out vec4 vColour; out float vShape; out float vAngle;
        void main() {
            vec2 ndc = vec2(pos.x / res.x * 2.0 - 1.0, (1.0 - pos.y / res.y * 2.0) * flipY);
            gl_Position = vec4(ndc, 0.0, 1.0);
            gl_PointSize = max(size, 1.0);
            vColour = colour; vShape = shape; vAngle = angle;
        }"""

    private val particleFs = """#version 300 es
        precision mediump float;
        in vec4 vColour; in float vShape; in float vAngle;
        uniform sampler2D smoke;
        uniform highp float flipY;
        out vec4 fragColor;
        void main() {
            vec2 p = gl_PointCoord * 2.0 - 1.0;          // -1 .. 1, y down
            p.y *= flipY;                                // drawn upside down into a texture
            float a;
            if (vShape < 0.5) {                          // Qt's glowdot
                float r = length(p);
                a = pow(clamp(1.0 - r, 0.0, 1.0), 1.6);
            } else if (vShape < 1.5) {                   // rain.svg: a streak along the velocity
                float c = cos(vAngle), s = sin(vAngle);
                vec2 q = vec2(c * p.x + s * p.y, -s * p.x + c * p.y);
                float w = 1.0 - smoothstep(0.03, 0.07, abs(q.y));
                a = w * clamp((q.x + 1.0) * 0.5, 0.0, 1.0) * 0.9 * step(abs(q.x), 1.0);
            } else if (vShape < 2.5) {                   // snow.svg
                float r = length(p);
                a = r < 0.45 ? mix(1.0, 0.85, r / 0.45) : mix(0.85, 0.0, clamp((r - 0.45) / 0.55, 0.0, 1.0));
            } else {                                     // smoke.png, turned
                float c = cos(vAngle), s = sin(vAngle);
                vec2 q = vec2(c * p.x - s * p.y, s * p.x + c * p.y) * 0.5 + 0.5;
                vec4 t = texture(smoke, q);
                fragColor = vec4(vColour.rgb * t.a, t.a) * vColour.a;   // tinted like ImageParticle
                return;
            }
            a *= vColour.a;
            fragColor = vec4(vColour.rgb * a, a);
        }"""

    private lateinit var progSky: Program; private lateinit var progClouds: Program
    private lateinit var progPhoto: Program; private lateinit var progVillage: Program
    private lateinit var progPatio: Program; private lateinit var progGlass: Program
    private lateinit var progCopy: Program; private lateinit var progSolid: Program
    private lateinit var progParticles: Program

    // ── geometry ──
    private var quadVbo = 0; private var quadVao = 0
    private var partVbo = 0; private var partVao = 0

    // ── render targets ──
    private class Fbo(val w: Int, val h: Int) {
        val tex = IntArray(1); val fb = IntArray(1)
        init {
            glGenTextures(1, tex, 0)
            glBindTexture(GL_TEXTURE_2D, tex[0])
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
            texParams()
            glGenFramebuffers(1, fb, 0)
            glBindFramebuffer(GL_FRAMEBUFFER, fb[0])
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, tex[0], 0)
            glBindFramebuffer(GL_FRAMEBUFFER, 0)
        }
        fun bind() { glBindFramebuffer(GL_FRAMEBUFFER, fb[0]); glViewport(0, 0, w, h) }
        fun release() { glDeleteFramebuffers(1, fb, 0); glDeleteTextures(1, tex, 0) }
    }

    private var skyFbo: Fbo? = null; private var cloudFbo: Fbo? = null
    private var liveSkyFbo: Fbo? = null; private var fwFbo: Fbo? = null; private var sceneFbo: Fbo? = null
    private var skyKey = ""

    // ── textures ──
    private var blackTex = 0; private var clearTex = 0; private var smokeTex = 0
    private var textTex = 0; private var textW = 0; private var textH = 0; private var textKey = ""

    private inner class SlotTextures(val photo: PhotoInfo, var holiday: String) {
        val tex = HashMap<String, Int>()
        var propsFor = holiday                 // holiday whose props are loading or loaded
        @Volatile var cancelled = false
        fun release() { cancelled = true; tex.values.forEach { glDeleteTextures(1, intArrayOf(it), 0) }; tex.clear() }
    }
    private val loaded = HashMap<PhotoSlot, SlotTextures>()
    private val uploads = ConcurrentLinkedQueue<() -> Unit>()

    private var w = 1; private var h = 1

    fun init() {
        progSky = load("sky"); progClouds = load("clouds"); progPhoto = load("photo")
        progVillage = load("village"); progPatio = load("patio"); progGlass = load("glass")
        progCopy = Program(link(effectVs, copyFs)); progSolid = Program(link(effectVs, solidFs))
        progParticles = Program(link(particleVs, particleFs))

        val ids = IntArray(2)
        glGenVertexArrays(2, ids, 0); quadVao = ids[0]; partVao = ids[1]
        glGenBuffers(2, ids, 0); quadVbo = ids[0]; partVbo = ids[1]
        val quad = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val qb = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(quad).also { it.flip() }
        glBindVertexArray(quadVao)
        glBindBuffer(GL_ARRAY_BUFFER, quadVbo)
        glBufferData(GL_ARRAY_BUFFER, quad.size * 4, qb, GL_STATIC_DRAW)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 8, 0)

        glBindVertexArray(partVao)
        glBindBuffer(GL_ARRAY_BUFFER, partVbo)
        val stride = scene.particles.stride * 4
        glEnableVertexAttribArray(0); glVertexAttribPointer(0, 2, GL_FLOAT, false, stride, 0)
        glEnableVertexAttribArray(1); glVertexAttribPointer(1, 1, GL_FLOAT, false, stride, 8)
        glEnableVertexAttribArray(2); glVertexAttribPointer(2, 4, GL_FLOAT, false, stride, 12)
        glEnableVertexAttribArray(3); glVertexAttribPointer(3, 1, GL_FLOAT, false, stride, 28)
        glEnableVertexAttribArray(4); glVertexAttribPointer(4, 1, GL_FLOAT, false, stride, 32)
        glBindVertexArray(0)

        blackTex = solidTexture(0xff000000.toInt())
        clearTex = solidTexture(0)
        smokeTex = decode("images/smoke.png", 0)?.let { upload(it) } ?: clearTex
        textTex = genTexture()
    }

    fun resize(width: Int, height: Int) {
        w = max(1, width); h = max(1, height)
        listOf(skyFbo, cloudFbo, liveSkyFbo, fwFbo, sceneFbo).forEach { it?.release() }
        skyFbo = null; cloudFbo = null; liveSkyFbo = null; fwFbo = null; sceneFbo = null
        skyKey = ""
        // photos are decoded for the screen size: reload them
        loaded.values.forEach { it.release() }; loaded.clear()
        scene.slotA.ready = false; scene.slotB.ready = false
    }

    fun release() {
        listOf(skyFbo, cloudFbo, liveSkyFbo, fwFbo, sceneFbo).forEach { it?.release() }
        loaded.values.forEach { it.release() }; loaded.clear()
    }

    private fun half() = Pair(ceil(w / 2.0).toInt(), ceil(h / 2.0).toInt())
    private fun fbo(cur: Fbo?, fw: Int, fh: Int): Fbo = if (cur != null && cur.w == fw && cur.h == fh) cur else { cur?.release(); Fbo(fw, fh) }

    // ── frame ──
    fun draw() {
        while (true) { val u = uploads.poll() ?: break; u() }
        syncSlots()

        val s = scene
        glDisable(GL_DEPTH_TEST)
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)

        val photoMode = s.photoMode
        val frontLayer = s.front
        val skyMix = if (photoMode) photoUniformsSkyMix(frontLayer) else 0.0
        val needSky = !photoMode || skyMix > 0

        // sky: cached, re-rendered only when its inputs change
        if (needSky) {
            val (hw, hh) = half()
            val (sw, sh) = if (photoMode) hw to hh else w to h
            skyFbo = fbo(skyFbo, sw, sh)
            val key = listOf(s.sunDir, s.moonDir, "%.3f".format(s.coverage.value), "%.3f".format(s.fog.value),
                "%.3f".format(s.snowGround.value), s.mountainSnow, "%.3f".format(s.moonPhase), sw).joinToString()
            if (key != skyKey) {
                skyKey = key
                skyFbo!!.bind(); glClearColor(0f, 0f, 0f, 1f); glClear(GL_COLOR_BUFFER_BIT)
                drawSky(-1f)
            }
            // clouds at half resolution
            cloudFbo = fbo(cloudFbo, hw, hh)
            cloudFbo!!.bind(); glClearColor(0f, 0f, 0f, 0f); glClear(GL_COLOR_BUFFER_BIT)
            drawClouds(-1f)
            if (photoMode) {
                liveSkyFbo = fbo(liveSkyFbo, hw, hh)
                liveSkyFbo!!.bind(); glClearColor(0f, 0f, 0f, 1f); glClear(GL_COLOR_BUFFER_BIT)
                copy(skyFbo!!.tex[0], 1f, -1f); copy(cloudFbo!!.tex[0], 1f, -1f)
            }
        }

        // fireworks into their own layer (the photo shader puts them in open sky)
        val fwLive = s.fireworksLive
        if (fwLive) {
            fwFbo = fbo(fwFbo, w, h)
            fwFbo!!.bind(); glClearColor(0f, 0f, 0f, 0f); glClear(GL_COLOR_BUFFER_BIT)
            drawParticles(-1f) { it !in s.weatherGroups }
        }
        val fwTex = if (fwLive) fwFbo!!.tex[0] else blackTex

        // the scene: to a texture when the glass in front is wet, else straight to the screen
        val glass = s.glassWet.value > 0.01
        val flip: Float
        if (glass) {
            sceneFbo = fbo(sceneFbo, w, h); sceneFbo!!.bind(); flip = -1f
        } else {
            glBindFramebuffer(GL_FRAMEBUFFER, 0); glViewport(0, 0, w, h); flip = 1f
        }
        glClearColor(0f, 0f, 0f, 1f); glClear(GL_COLOR_BUFFER_BIT)

        if (photoMode) {
            for (slot in listOf(s.slotA, s.slotB)) {
                val t = loaded[slot] ?: continue
                if (!slot.ready || slot.opacity.value <= 0.0) continue
                drawPhoto(slot, t, fwTex, flip)
            }
        } else {
            copy(skyFbo!!.tex[0], 1f, flip)
            copy(cloudFbo!!.tex[0], 1f, flip)
            if (fwLive) copy(fwTex, 1f, flip)
            drawVillage(flip)
            drawParticles(flip) { it in s.weatherGroups }
        }

        // lightning: a soft full-screen flash
        val fo = (s.flash * (0.22 - s.nightness * 0.1)).toFloat()
        if (fo > 0.001f) solid(0xdf / 255f * fo, 0xe6 / 255f * fo, 1f * fo, fo, flip)

        if (patioStyle() != "off") drawPatio(flip)

        if (glass) {
            glBindFramebuffer(GL_FRAMEBUFFER, 0); glViewport(0, 0, w, h)
            glClearColor(0f, 0f, 0f, 1f); glClear(GL_COLOR_BUFFER_BIT)
            drawGlass(sceneFbo!!.tex[0])
        }

        drawReadout()
    }

    private fun patioStyle(): String {
        val s = scene
        val p = s.cfg.patioStyle
        if (!s.cfg.showPatio) return "off"
        if (p != "auto") return p
        if (!s.photoMode) return "full"
        return if (s.chosen != null && s.chosen!!.scene != "wild") "lights" else "off"
    }

    // ── layers ──
    private fun quad() { glBindVertexArray(quadVao); glDrawArrays(GL_TRIANGLE_STRIP, 0, 4) }
    private fun use(p: Program, flip: Float) { glUseProgram(p.id); p.raw1f("flipY", flip); p.f("qt_Opacity", 1f) }
    private fun res(p: Program) = p.v2("resolution", scene.logicalW, scene.logicalH)

    private fun drawSky(flip: Float) {
        val s = scene; val p = progSky
        use(p, flip); res(p)
        p.v3("sunDir", s.sunDir); p.v3("sunCol", s.sky.sun); p.v3("zenCol", s.sky.zen); p.v3("horCol", s.sky.hor)
        p.v3("moonDir", s.moonDir); p.f("moonPhase", s.moonPhase); p.f("snowGround", s.snowGround.value)
        p.f("overcast", s.coverage.value); p.f("fog", s.fog.value); p.f("mountainSnow", s.mountainSnow)
        quad()
    }

    private fun drawClouds(flip: Float) {
        val s = scene; val p = progClouds
        use(p, flip); res(p)
        p.v3("sunDir", s.sunDir); p.v3("sunCol", s.sky.sun); p.v3("zenCol", s.sky.zen); p.v3("horCol", s.sky.hor)
        p.v2("windOffset", s.windOffX.toFloat(), s.windOffY.toFloat())
        p.f("coverage", s.coverage.value); p.f("darkness", s.darkness.value); p.f("time", s.clock)
        p.f("fog", s.fog.value); p.f("flash", s.flash * 0.6); p.f("cityGlow", s.nightness * s.coverage.value)
        quad()
    }

    private fun photoUniformsSkyMix(slot: PhotoSlot): Double {
        val b = slot.photo?.bucket ?: return 0.0
        val sunny = b in PhotoLibrary.sunnyBuckets
        return if (scene.cfg.liveSky && sunny) clamp01((scene.coverage.value - 0.35) / 0.4) * 0.9 else 0.0
    }

    private fun drawPhoto(slot: PhotoSlot, t: SlotTextures, fwTex: Int, flip: Float) {
        val s = scene; val p = progPhoto
        val b = slot.photo!!.bucket
        val isNight = b in PhotoLibrary.nightBuckets
        val isSnowy = b in PhotoLibrary.snowyBuckets
        val isDusk = b in PhotoLibrary.duskBuckets
        val sunny = b in PhotoLibrary.sunnyBuckets
        val sy = s.sunDir.y.toDouble()
        use(p, flip); res(p)
        p.f("qt_Opacity", slot.opacity.value)
        p.f("photoAspect", slot.aspect)
        p.f("zoom", s.zoom)
        p.v2("pan", s.panX(slot).toFloat(), s.panY.toFloat())
        p.f("time", s.clock)
        p.f("relight", if (isNight) 0.0 else s.nightness)
        p.f("dusk", if (isDusk || isNight) 0.0 else smooth(0.25, 0.02, sy) * (1 - s.nightness) * (1 - s.coverage.value * 0.7))
        p.f("lightsOn", smooth(0.06, -0.04, sy))
        p.f("snow", s.snowGround.value * if (isSnowy) 0.25 else 1.0)
        p.f("snowing", if (s.kind == "snow") max(0.4, s.intensity) else 0.0)
        p.f("wetness", s.wetness.value)
        p.f("rain", if (s.kind == "rain" || s.kind == "storm") max(0.4, s.intensity) else 0.0)
        p.f("fog", s.fog.value)
        p.f("flash", s.flash * 0.7)
        p.f("windAmt", clamp01(s.effWind / 25))
        p.f("windX", s.windX)
        p.f("gloom", if (sunny) clamp01((s.coverage.value - 0.45) / 0.5) else 0.0)
        p.f("skyMix", photoUniformsSkyMix(slot))
        val hor = s.sky.hor; val g = (hor.x + hor.y + hor.z) / 3; val k = (s.coverage.value * 0.75).toFloat()
        val n = (s.nightness * (0.4 + s.fog.value)).toFloat()
        p.v3("fogCol", V3(hor.x + (g - hor.x) * k + 0.05f * n, hor.y + (g - hor.y) * k + 0.043f * n, hor.z + (g - hor.z) * k + 0.038f * n))
        val pal = s.pal
        p.v3("pal1", pal[0]); p.v3("pal2", pal[1]); p.v3("pal3", pal[2])
        p.f("decorOn", if (s.holiday.name != "none") 1f else 0f)
        val fl = s.fwLevel.value.toFloat()
        p.v3("fwLight", floatArrayOf(s.fwColour[0] * fl, s.fwColour[1] * fl, s.fwColour[2] * fl))
        p.f("fwOn", if (s.fireworksOn || fl > 0) 1f else 0f)
        p.tex("photo", 1, t.tex["photo"] ?: blackTex)
        p.tex("maps", 2, t.tex["maps"] ?: blackTex)
        p.tex("maps2", 3, t.tex["maps2"] ?: blackTex)
        p.tex("liveSky", 4, liveSkyFbo?.tex?.get(0) ?: blackTex)
        p.tex("decor", 5, t.tex["decor"] ?: blackTex)
        p.tex("fw", 6, fwTex)
        p.tex("maps3", 7, t.tex["maps3"] ?: blackTex)
        p.tex("skyMask", 8, t.tex["sky"] ?: blackTex)
        p.tex("props", 9, t.tex["props"] ?: clearTex)
        p.tex("propsGlow", 10, t.tex["glow"] ?: blackTex)
        quad()
    }

    private fun drawVillage(flip: Float) {
        val s = scene; val p = progVillage
        use(p, flip); res(p)
        p.v3("sunDir", s.sunDir); p.v3("sunCol", s.sky.sun); p.v3("zenCol", s.sky.zen); p.v3("horCol", s.sky.hor)
        val pal = s.pal
        p.v3("pal1", pal[0]); p.v3("pal2", pal[1]); p.v3("pal3", pal[2])
        p.f("time", s.clock); p.f("lightsOn", smooth(0.06, -0.04, s.sunDir.y.toDouble()))
        p.f("snow", s.snowGround.value); p.f("wetness", s.wetness.value)
        p.f("rain", if (s.kind == "rain" || s.kind == "storm") max(0.5, s.intensity) else 0.0)
        p.f("windAmt", clamp01(s.effWind / 25)); p.f("fog", s.fog.value); p.f("flash", s.flash * 0.6)
        p.f("coverage", s.coverage.value); p.f("holiday", (Holidays.ids[s.holiday.name] ?: 0).toFloat())
        quad()
    }

    private fun drawPatio(flip: Float) {
        val s = scene; val p = progPatio
        use(p, flip); res(p)
        p.f("railing", if (patioStyle() == "full") 1f else 0f)
        p.v3("sunDir", s.sunDir); p.v3("sunCol", s.sky.sun); p.v3("zenCol", s.sky.zen)
        p.f("time", s.clock); p.f("lightsOn", s.patioLights.value)
        p.f("windAmt", clamp01(s.effWind / 25)); p.f("snowGround", s.snowGround.value); p.f("wet", s.wetness.value)
        p.v3("pal1", s.stringColour(0)); p.v3("pal2", s.stringColour(1)); p.v3("pal3", s.stringColour(2))
        p.f("multi", if (s.lightsColour == "multi") 1f else 0f)
        quad()
    }

    private fun drawGlass(sceneTex: Int) {
        val s = scene; val p = progGlass
        use(p, 1f); res(p)
        p.f("time", s.clock); p.f("amount", s.glassWet.value); p.f("windX", s.windX)
        p.tex("scene", 1, sceneTex)
        quad()
    }

    private fun copy(tex: Int, opacity: Float, flip: Float) {
        val p = progCopy
        glUseProgram(p.id); p.raw1f("flipY", flip); p.raw1f("opacity", opacity)
        p.tex("src", 0, tex)
        quad()
    }

    private fun solid(r: Float, g: Float, b: Float, a: Float, flip: Float) {
        val p = progSolid
        glUseProgram(p.id); p.raw1f("flipY", flip)
        glUniform4f(p.loc("colour"), r, g, b, a)
        quad()
    }

    private fun drawParticles(flip: Float, filter: (Int) -> Boolean) {
        val (buf, n) = scene.particles.vertices(filter)
        if (n == 0) return
        val p = progParticles
        glUseProgram(p.id)
        glUniform2f(p.loc("res"), w.toFloat(), h.toFloat()); p.raw1f("flipY", flip)
        p.tex("smoke", 0, smokeTex)
        glBindVertexArray(partVao)
        glBindBuffer(GL_ARRAY_BUFFER, partVbo)
        glBufferData(GL_ARRAY_BUFFER, n * scene.particles.stride * 4, buf, GL_STREAM_DRAW)
        glDrawArrays(GL_POINTS, 0, n)
        glBindVertexArray(0)
    }

    // ── readout in the top-right corner ──
    private fun drawReadout() {
        val r = scene.readout() ?: return
        val key = "${r.first}|${r.second}|${r.third}|$w"
        if (key != textKey) { textKey = key; renderText(r) }
        if (textW == 0) return
        // place the bitmap with a viewport the size of the text
        val dp = scene.dp
        val top = max(h * 0.05f, 56f * dp)
        val right = h * 0.035f
        val x = (w - right - textW).toInt(); val y = (h - top - textH).toInt()
        glViewport(x, y, textW, textH)
        copy(textTex, 0.85f, 1f)
        glViewport(0, 0, w, h)
    }

    private fun renderText(r: Triple<String, String, String>) {
        val fs = scene.logicalH / 50f * scene.dp
        val light = Typeface.create("sans-serif-light", Typeface.NORMAL)
        fun paint(size: Float, tf: Typeface?, alpha: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; typeface = tf; color = Color.argb(alpha, 255, 255, 255)
            textAlign = Paint.Align.RIGHT
            setShadowLayer(fs * 0.35f, 0f, fs * 0.08f, Color.argb(180, 0, 0, 0))
        }
        val p1 = paint(fs * 2.4f, light, 255); val p2 = paint(fs, Typeface.DEFAULT, 255); val p3 = paint(fs * 0.75f, Typeface.DEFAULT, 178)
        val pad = fs * 0.6f
        val width = max(p1.measureText(r.first), max(p2.measureText(r.second), p3.measureText(r.third))) + pad * 2
        val l1 = p1.fontSpacing * 0.95f; val l2 = p2.fontSpacing; val l3 = p3.fontSpacing
        val height = l1 + l2 + l3 + pad * 2
        val bmp = Bitmap.createBitmap(ceil(width).toInt(), ceil(height).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val x = width - pad
        var y = pad - p1.ascent() * 0.92f
        c.drawText(r.first, x, y, p1); y += l1 * 0.05f + l2 * 0.9f
        c.drawText(r.second, x, y, p2); y += l3 * 1.05f
        c.drawText(r.third, x, y, p3)
        glBindTexture(GL_TEXTURE_2D, textTex)
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, bmp, 0)
        textW = bmp.width; textH = bmp.height
        bmp.recycle()
    }

    // ── photo textures ──
    /** Load textures for each slot's photo (and the current holiday's props); drop old ones. */
    private fun syncSlots() {
        val holiday = scene.holiday.name
        for (slot in listOf(scene.slotA, scene.slotB)) {
            val want = slot.photo
            val have = loaded[slot]
            if (want == null) {
                if (have != null) { have.release(); loaded.remove(slot) }
                continue
            }
            if (have != null && have.photo == want) {
                // same photo, new holiday: swap just the props without blanking the photo
                if (have.propsFor != holiday) { have.propsFor = holiday; loadProps(slot, have, holiday) }
                continue
            }
            have?.release()
            slot.ready = false
            val t = SlotTextures(want, holiday)
            loaded[slot] = t
            loadAll(slot, t)
        }
    }

    private fun decodeHeight(): Int {
        // decoded at screen size plus room for the slow zoom, at most 2600 px high
        return ceil(min(2600.0, max(h.toDouble(), w / 1.41) * 1.15)).toInt()
    }

    private fun loadAll(slot: PhotoSlot, t: SlotTextures) {
        val dir = t.photo.dir
        val dh = decodeHeight()
        val holiday = t.holiday
        Net.io.execute {
            try {
                val bm = HashMap<String, Bitmap?>()
                bm["photo"] = decode("$dir/photo.jpg", dh)
                bm["maps"] = decode("$dir/maps.png", 0); bm["maps2"] = decode("$dir/maps2.png", 0)
                bm["maps3"] = decode("$dir/maps3.png", 0); bm["sky"] = decode("$dir/sky.png", 0)
                bm["decor"] = decode("$dir/decor.png", h)
                if (holiday != "none") {
                    bm["props"] = decode("$dir/props_$holiday.png", 0)
                    bm["glow"] = decode("$dir/glow_$holiday.png", 0)
                }
                val skyline = scene.photos.skyline(t.photo)
                val photo = bm["photo"]
                if (photo == null) { Log.w(TAG, "couldn't load $dir"); return@execute }
                val aspect = photo.width.toFloat() / max(1, photo.height)
                uploads.add {
                    if (t.cancelled || loaded[slot] !== t) { bm.values.forEach { it?.recycle() }; return@add }
                    for ((k, b) in bm) if (b != null) { t.tex[k] = upload(b) }
                    slot.aspect = aspect; slot.skyline = skyline
                    slot.ready = true
                }
            } catch (e: OutOfMemoryError) {
                Log.e(TAG, "out of memory loading $dir")
            }
        }
    }

    private fun loadProps(slot: PhotoSlot, t: SlotTextures, holiday: String) {
        val dir = t.photo.dir
        Net.io.execute {
            val props = if (holiday != "none") decode("$dir/props_$holiday.png", 0) else null
            val glow = if (holiday != "none") decode("$dir/glow_$holiday.png", 0) else null
            uploads.add {
                if (t.cancelled || loaded[slot] !== t || t.propsFor != holiday) { props?.recycle(); glow?.recycle(); return@add }
                listOf("props", "glow").forEach { k -> t.tex.remove(k)?.let { glDeleteTextures(1, intArrayOf(it), 0) } }
                props?.let { t.tex["props"] = upload(it) }
                glow?.let { t.tex["glow"] = upload(it) }
                t.holiday = holiday
            }
        }
    }

    /** Decode an asset, scaled down to about [maxHeight] (0 = as is). Null if it isn't there. */
    private fun decode(path: String, maxHeight: Int): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false }
        if (maxHeight > 0) {
            val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            assets.open(path).use { BitmapFactory.decodeStream(it, null, b) }
            var ss = 1
            while (b.outHeight / (ss * 2) >= maxHeight) ss *= 2
            o.inSampleSize = ss
        }
        val bmp = assets.open(path).use { BitmapFactory.decodeStream(it, null, o) }
        if (bmp != null && maxHeight > 0 && bmp.height > maxHeight * 1.05) {
            val s = Bitmap.createScaledBitmap(bmp, (bmp.width.toLong() * maxHeight / bmp.height).toInt(), maxHeight, true)
            if (s !== bmp) bmp.recycle()
            s
        } else bmp
    } catch (e: java.io.IOException) { null }

    private fun upload(b: Bitmap): Int {
        val id = genTexture()
        glBindTexture(GL_TEXTURE_2D, id)
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, b, 0)       // premultiplied, like Qt's images
        b.recycle()
        return id
    }

    private fun genTexture(): Int {
        val ids = IntArray(1); glGenTextures(1, ids, 0)
        glBindTexture(GL_TEXTURE_2D, ids[0]); texParams()
        return ids[0]
    }

    private fun solidTexture(argb: Int): Int {
        val b = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(argb) }
        return upload(b)
    }

    // ── shader compiling ──
    private fun load(name: String): Program {
        val src = assets.open("shaders/$name.frag").bufferedReader().use { it.readText() }
        return Program(link(effectVs, src, name))
    }

    private fun compile(type: Int, src: String, name: String): Int {
        val s = glCreateShader(type)
        glShaderSource(s, src.trimIndent())
        glCompileShader(s)
        val ok = IntArray(1); glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException("$name: " + glGetShaderInfoLog(s))
        return s
    }

    private fun link(vs: String, fs: String, name: String = "builtin"): Int {
        val p = glCreateProgram()
        glAttachShader(p, compile(GL_VERTEX_SHADER, vs, "$name.vert"))
        glAttachShader(p, compile(GL_FRAGMENT_SHADER, fs, name))
        glLinkProgram(p)
        val ok = IntArray(1); glGetProgramiv(p, GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException("$name link: " + glGetProgramInfoLog(p))
        return p
    }

    companion object {
        fun texParams() {
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        }
    }
}

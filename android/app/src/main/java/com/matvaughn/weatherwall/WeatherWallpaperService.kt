package com.matvaughn.weatherwall

import android.content.SharedPreferences
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.SurfaceHolder

/**
 * The live wallpaper. Each engine (the home screen, and the preview while
 * you're choosing it) runs its own GL thread that draws at 15 fps when calm
 * and 30 fps in rain, snow or fireworks, and stops completely while the
 * wallpaper is hidden.
 */
class WeatherWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = WeatherEngine()

    inner class WeatherEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private var thread: GLThread? = null
        private lateinit var scene: Scene

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            scene = Scene(applicationContext, library(this@WeatherWallpaperService))
            scene.cfg.prefs.registerOnSharedPreferenceChangeListener(this)
            setOffsetNotificationsEnabled(true)
        }

        override fun onDestroy() {
            scene.cfg.prefs.unregisterOnSharedPreferenceChangeListener(this)
            thread?.quit(); thread = null
            super.onDestroy()
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            thread = GLThread(holder, scene, resources.displayMetrics.density).also {
                it.setPaused(!isVisible)
                it.start()
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            thread?.resize(width, height)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            thread?.quit(); thread = null
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            thread?.setPaused(!visible)
        }

        override fun onOffsetsChanged(xOffset: Float, yOffset: Float, xStep: Float, yStep: Float, xPixels: Int, yPixels: Int) {
            // launchers that don't scroll the wallpaper send 0 (or nothing): keep it centred then
            scene.xOffset = if (xStep > 0f && xStep < 1f) xOffset else 0.5f
        }

        override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) {
            // our own location updates don't need a full reset
            if (key == Config.LATITUDE || key == Config.LONGITUDE || key == Config.PLACE_NAME) {
                if (scene.cfg.followLocation) return
            }
            thread?.post { scene.reloadConfig() }
        }
    }

    companion object {
        private var lib: PhotoLibrary? = null
        @Synchronized fun library(s: WallpaperService): PhotoLibrary =
            lib ?: PhotoLibrary(s.applicationContext.assets).also { lib = it }
    }
}

/** EGL + render loop on its own thread. */
class GLThread(private val holder: SurfaceHolder, private val scene: Scene, private val density: Float) : Thread("weatherwall-gl") {
    private val lock = Object()
    private var paused = false
    private var quit = false
    private var newW = 0; private var newH = 0
    private val tasks = ArrayList<() -> Unit>()

    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var renderer: Renderer? = null

    fun setPaused(p: Boolean) = synchronized(lock) { paused = p; lock.notifyAll() }
    fun resize(w: Int, h: Int) = synchronized(lock) { newW = w; newH = h; lock.notifyAll() }
    fun post(task: () -> Unit) = synchronized(lock) { tasks.add(task); lock.notifyAll() }
    fun quit() {
        synchronized(lock) { quit = true; lock.notifyAll() }
        if (currentThread() !== this) join(3000)
    }

    override fun run() {
        try {
            if (!initEgl()) return
            val r = Renderer(scene.context, scene)
            renderer = r
            r.init()
            var last = System.currentTimeMillis()
            var w = 0; var h = 0
            while (true) {
                val jobs: List<() -> Unit>
                synchronized(lock) {
                    while (!quit && paused && tasks.isEmpty()) lock.wait()
                    if (quit) return
                    if (newW != w || newH != h) {
                        w = newW; h = newH
                        if (w > 0 && h > 0) { scene.resize(w, h, density); r.resize(w, h) }
                    }
                    jobs = ArrayList(tasks); tasks.clear()
                }
                jobs.forEach { it() }
                if (paused || w <= 0) { last = System.currentTimeMillis(); continue }

                val t = System.currentTimeMillis()
                scene.update(t, (t - last) / 1000.0)
                last = t
                r.draw()
                if (!EGL14.eglSwapBuffers(display, surface)) {
                    val err = EGL14.eglGetError()
                    Log.w("weatherwall", "eglSwapBuffers failed: 0x${Integer.toHexString(err)}")
                    if (err == EGL14.EGL_BAD_SURFACE || err == EGL14.EGL_BAD_NATIVE_WINDOW || err == EGL14.EGL_CONTEXT_LOST) return
                }
                val frame = 1000L / scene.fps
                val spent = System.currentTimeMillis() - t
                if (spent < frame) synchronized(lock) { if (!quit && tasks.isEmpty()) lock.wait(frame - spent) }
            }
        } catch (e: Throwable) {
            Log.e("weatherwall", "render thread failed", e)
        } finally {
            runCatching { renderer?.release() }
            destroyEgl()
        }
    }

    private fun initEgl(): Boolean {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2)
        if (!EGL14.eglInitialize(display, v, 0, v, 1)) return false
        val attribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 0,
            EGL14.EGL_DEPTH_SIZE, 0, EGL14.EGL_STENCIL_SIZE, 0,
            EGL14.EGL_NONE)
        val configs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        if (!EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, n, 0) || n[0] == 0) return false
        val cfg = configs[0]
        context = EGL14.eglCreateContext(display, cfg, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        if (context == EGL14.EGL_NO_CONTEXT) return false
        surface = EGL14.eglCreateWindowSurface(display, cfg, holder.surface, intArrayOf(EGL14.EGL_NONE), 0)
        if (surface == EGL14.EGL_NO_SURFACE) return false
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return false
        val f = holder.surfaceFrame
        synchronized(lock) { if (newW == 0) { newW = f.width(); newH = f.height() } }
        return true
    }

    private fun destroyEgl() {
        if (display == EGL14.EGL_NO_DISPLAY) return
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        // no eglTerminate: the display is shared with the other engine (preview / home screen)
        display = EGL14.EGL_NO_DISPLAY
    }
}

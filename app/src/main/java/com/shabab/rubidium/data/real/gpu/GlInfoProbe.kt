package com.shabab.rubidium.data.real.gpu

import android.opengl.EGL14
import android.opengl.EGLExt
import android.opengl.EGLConfig
import android.opengl.EGLDisplay
import android.opengl.GLES20
import android.opengl.GLES30
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * W3.3 — offscreen EGL probe for the real GPU strings.
 *
 * Runs on a dedicated single thread, creates a 1×1 pbuffer context,
 * reads the GL/EGL strings, and always destroys the context, surface
 * and display in `finally` — the context is never kept alive after
 * probing. The probe runs at most once per app launch and the result
 * is cached for the process, so opening the GPU tab five times still
 * creates exactly one EGL context (see the log lines).
 *
 * GL is never called on the main thread: [probe] blocks the caller for
 * at most 3 s (the SoC flow runs on Dispatchers.IO) and returns the
 * cached result afterwards.
 */
class GlInfoProbe {

    data class GlInfo(
        val renderer: String,
        val vendor: String,
        val versionString: String,
        val eglVendor: String,
        val eglVersion: String,
        val eglExtensions: String,
        val maxTextureSize: Int,
        val extensions: List<String>
    )

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "gl-info-probe").apply { isDaemon = true }
    }

    private val lock = Any()
    private var attempted = false
    private var cached: GlInfo? = null

    /** The probe result, or null when the device has no usable EGL. */
    fun probe(): GlInfo? {
        synchronized(lock) {
            if (attempted) return cached
            attempted = true
        }
        val result = runCatching {
            val future = executor.submit<GlInfo?> { probeOnThread() }
            future.get(3, TimeUnit.SECONDS)
        }.onFailure { error ->
            Log.w(TAG, "EGL probe failed or timed out", error)
        }.getOrNull()
        synchronized(lock) { cached = result }
        return result
    }

    private fun probeOnThread(): GlInfo? {
        var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var surface = EGL14.EGL_NO_SURFACE
        var context = EGL14.EGL_NO_CONTEXT
        try {
            Log.d(TAG, "EGL probe: creating offscreen context (once per launch)")
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return null
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return null
            val config = chooseConfig(display, EGLExt.EGL_OPENGL_ES3_BIT_KHR)
                ?: chooseConfig(display, EGL14.EGL_OPENGL_ES2_BIT)
                ?: return null
            val surfaceAttribs = intArrayOf(
                EGL14.EGL_WIDTH, 1,
                EGL14.EGL_HEIGHT, 1,
                EGL14.EGL_NONE
            )
            surface = EGL14.eglCreatePbufferSurface(display, config, surfaceAttribs, 0)
            if (surface == EGL14.EGL_NO_SURFACE) return null
            var contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(
                display, config, EGL14.EGL_NO_CONTEXT, contextAttribs, 0
            )
            if (context == EGL14.EGL_NO_CONTEXT) {
                contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
                context = EGL14.eglCreateContext(
                    display, config, EGL14.EGL_NO_CONTEXT, contextAttribs, 0
                )
                if (context == EGL14.EGL_NO_CONTEXT) return null
            }
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return null

            val renderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: "—"
            val vendor = GLES20.glGetString(GLES20.GL_VENDOR) ?: "—"
            val versionString = GLES20.glGetString(GLES20.GL_VERSION) ?: "—"
            val eglVendor = EGL14.eglQueryString(display, EGL14.EGL_VENDOR) ?: "—"
            val eglVersion = EGL14.eglQueryString(display, EGL14.EGL_VERSION) ?: "—"
            val eglExtensions = EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS) ?: ""
            val maxTexture = IntArray(1)
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTexture, 0)

            var extensionsString = GLES20.glGetString(GLES20.GL_EXTENSIONS)
            if (extensionsString.isNullOrBlank() && versionString.startsWith("OpenGL ES 3.")) {
                // ES3: GL_EXTENSIONS may be empty; enumerate instead.
                val count = IntArray(1)
                GLES30.glGetIntegerv(GLES30.GL_NUM_EXTENSIONS, count, 0)
                val list = mutableListOf<String>()
                for (i in 0 until count[0]) {
                    GLES30.glGetStringi(GLES30.GL_EXTENSIONS, i)?.let { list += it }
                }
                extensionsString = list.joinToString(" ")
            }
            val extensions = GpuInfo.parseExtensions(extensionsString)
            Log.d(
                TAG,
                "EGL probe ok: $renderer / $versionString " +
                    "(${extensions.size} extensions, max texture ${maxTexture[0]})"
            )
            return GlInfo(
                renderer = renderer,
                vendor = vendor,
                versionString = versionString,
                eglVendor = eglVendor,
                eglVersion = eglVersion,
                eglExtensions = eglExtensions,
                maxTextureSize = maxTexture[0],
                extensions = extensions
            )
        } catch (error: Exception) {
            Log.w(TAG, "EGL probe failed", error)
            return null
        } finally {
            if (display != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(
                    display,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT
                )
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                EGL14.eglTerminate(display)
            }
        }
    }

    private fun chooseConfig(display: EGLDisplay, renderableType: Int): EGLConfig? {
        val attribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, renderableType,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 0,
            EGL14.EGL_STENCIL_SIZE, 0,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, numConfigs, 0)) return null
        return if (numConfigs[0] > 0) configs[0] else null
    }

    companion object {
        private const val TAG = "GlInfoProbe"
    }
}

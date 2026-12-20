package com.phonediagnostic.data

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext

/**
 * Sustained GPU load: draws a deliberately expensive fragment shader into an
 * offscreen 1280×720 buffer as fast as the GPU allows, and records frames per
 * second each second. A phone that throttles under heat shows the rate
 * sagging over the run; [Result.sustainedPercent] is the last stretch
 * against the best stretch, the same idea as the CPU load test.
 *
 * Nothing is shown on screen and no permission is needed.
 */
object GpuStressTester {

    data class Result(
        val fpsPerSecond: List<Float>,
        val peakFps: Float,
        val endFps: Float,
        /** End rate as a percentage of peak; below ~70 means real throttling. */
        val sustainedPercent: Int,
        val renderer: String,
        val startTempC: Float?,
        val endTempC: Float?
    )

    class Unsupported(message: String) : Exception(message)

    private const val WIDTH = 1280
    private const val HEIGHT = 720
    /** Seconds averaged for the peak and end figures, so one hitch does not decide them. */
    private const val WINDOW = 5

    /**
     * Pure. Peak = best [WINDOW]-second average, end = last [WINDOW]-second
     * average, sustained = end / peak.
     */
    fun summarise(fps: List<Float>): Triple<Float, Float, Int> {
        if (fps.isEmpty()) return Triple(0f, 0f, 0)
        val w = minOf(WINDOW, fps.size)
        val windows = fps.windowed(w, 1) { it.average().toFloat() }
        val peak = windows.max()
        val end = windows.last()
        val pct = if (peak > 0f) (end / peak * 100f).toInt().coerceIn(0, 100) else 0
        return Triple(peak, end, pct)
    }

    private val VERTEX = """
        attribute vec2 pos;
        varying vec2 uv;
        void main() { uv = pos * 0.5 + 0.5; gl_Position = vec4(pos, 0.0, 1.0); }
    """.trimIndent()

    // A fixed-length loop of transcendental maths per pixel: heavy, but every
    // GPU handles it, and the compiler cannot fold it away because it depends
    // on the pixel position and the frame time.
    private val FRAGMENT = """
        precision highp float;
        varying vec2 uv;
        uniform float t;
        void main() {
            vec2 p = uv * 4.0 - 2.0;
            vec3 c = vec3(0.0);
            for (int i = 0; i < 96; i++) {
                float fi = float(i);
                p = vec2(sin(p.y * 1.3 + t + fi * 0.07), cos(p.x * 1.7 - t + fi * 0.05)) * 1.02;
                c += vec3(abs(sin(p.x * 3.0)), abs(cos(p.y * 2.0)), abs(sin(p.x * p.y))) * 0.012;
            }
            gl_FragColor = vec4(c, 1.0);
        }
    """.trimIndent()

    suspend fun run(
        durationSec: Int,
        batteryTempC: () -> Float?,
        onSecond: (second: Int, fps: Float) -> Unit
    ): Result {
        // EGL contexts belong to one thread; keep the whole run on one.
        val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "gpu-stress") }
        val dispatcher = executor.asCoroutineDispatcher()
        try {
            return withContext(dispatcher) { runOnThisThread(durationSec, batteryTempC, onSecond) }
        } finally {
            dispatcher.close()
        }
    }

    private suspend fun runOnThisThread(
        durationSec: Int,
        batteryTempC: () -> Float?,
        onSecond: (Int, Float) -> Unit
    ): Result {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display == EGL14.EGL_NO_DISPLAY) throw Unsupported("No EGL display")
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) throw Unsupported("EGL init failed")
        try {
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            val attribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_NONE
            )
            if (!EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, count, 0) || count[0] == 0) {
                throw Unsupported("No offscreen GL config")
            }
            val context = EGL14.eglCreateContext(
                display, configs[0], EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
            )
            val surface = EGL14.eglCreatePbufferSurface(
                display, configs[0], intArrayOf(EGL14.EGL_WIDTH, WIDTH, EGL14.EGL_HEIGHT, HEIGHT, EGL14.EGL_NONE), 0
            )
            if (context == EGL14.EGL_NO_CONTEXT || surface == EGL14.EGL_NO_SURFACE) throw Unsupported("No GL context")
            try {
                EGL14.eglMakeCurrent(display, surface, surface, context)
                val program = buildProgram()
                val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
                val quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
                    .put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)).apply { position(0) }
                val posLoc = GLES20.glGetAttribLocation(program, "pos")
                val tLoc = GLES20.glGetUniformLocation(program, "t")
                GLES20.glUseProgram(program)
                GLES20.glViewport(0, 0, WIDTH, HEIGHT)
                GLES20.glEnableVertexAttribArray(posLoc)
                GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, quad)

                val startTemp = batteryTempC()
                val fps = ArrayList<Float>()
                val start = System.nanoTime()
                var secondStart = start
                var frames = 0
                while (fps.size < durationSec) {
                    coroutineContext.ensureActive()
                    GLES20.glUniform1f(tLoc, ((System.nanoTime() - start) / 1e9).toFloat())
                    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                    // Wait for the GPU so each frame is real work, not a queue.
                    GLES20.glFinish()
                    frames++
                    val now = System.nanoTime()
                    if (now - secondStart >= 1_000_000_000L) {
                        val rate = frames * 1e9f / (now - secondStart)
                        fps += rate
                        onSecond(fps.size, rate)
                        frames = 0
                        secondStart = now
                    }
                }
                GLES20.glDeleteProgram(program)
                val (peak, end, pct) = summarise(fps)
                return Result(fps, peak, end, pct, renderer, startTemp, batteryTempC())
            } finally {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(display, surface)
                EGL14.eglDestroyContext(display, context)
            }
        } finally {
            EGL14.eglTerminate(display)
        }
    }

    private fun buildProgram(): Int {
        fun compile(type: Int, src: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, src)
            GLES20.glCompileShader(shader)
            val ok = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) throw Unsupported("Shader: " + GLES20.glGetShaderInfoLog(shader))
            return shader
        }
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, compile(GLES20.GL_VERTEX_SHADER, VERTEX))
        GLES20.glAttachShader(program, compile(GLES20.GL_FRAGMENT_SHADER, FRAGMENT))
        GLES20.glLinkProgram(program)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) throw Unsupported("Link: " + GLES20.glGetProgramInfoLog(program))
        return program
    }
}

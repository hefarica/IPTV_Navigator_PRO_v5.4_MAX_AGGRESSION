package com.ape.crystalagent

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import dev.venice.ottshim.OttMediaEvidence
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Ten-second, non-focusable OSD. A reachable API is NOT proof of OTT audiovisual integration.
 * OTT source: identity exposed by its MediaSession, never global audio or unscoped VPS logs.
 * No overlay if the app does not provide a media identity. No change to playback or provider.
 */
object ApeZapOsd {
    private const val OTT = "studio.scillarium.ottnavigator"
    private val main = Handler(Looper.getMainLooper())
    private val gate = OsdWindowGate()
    private val client = OkHttpClient.Builder()
        .callTimeout(3, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()
    private var context: Context? = null
    private var endpoint: HttpUrl? = null
    private var foreground = ""
    private var ottId: String? = null
    private var ottTitle: String? = null
    private var view: TextView? = null
    private var wm: WindowManager? = null
    private var timer: Runnable? = null
    private var request: Call? = null
    private var currentGeneration = 0L
    private var currentKind = ""
    private var currentTitle = ""
    private var apiLabel = ""
    private var apiColor = Color.LTGRAY

    fun start(ctx: Context, base: String) {
        val app = ctx.applicationContext
        main.post {
            context = app
            endpoint = healthUrl(base)
            OttMediaEvidence.listener = { id, title -> onOttMedia(id, title) }
        }
    }
    private fun healthUrl(base: String): HttpUrl? =
        base.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }
            ?.newBuilder()?.encodedPath("/ape/ott/osd-health")?.query(null)?.fragment(null)?.build()

    /** Existing foreground sensor. Never records content from other apps. */
    fun onForeground(pkg: String) {
        if (pkg.isBlank()) return
        main.post {
            val old = foreground
            foreground = pkg
            if (pkg == OTT) {
                if (old != OTT) {
                    gate.leave()
                    clearWindow()
                    showOtt()
                }
            } else if (old == OTT || (currentKind == "ape" && pkg != context?.packageName)) {
                gate.leave()
                clearWindow()
            }
        }
    }
    private fun onOttMedia(id: String?, title: String?) {
        main.post {
            val next = id?.trim()?.takeIf { it.isNotEmpty() }
            if (next == null) {
                ottId = null; ottTitle = null
                if (foreground == OTT && currentKind == "ott") {
                    gate.leave(); clearWindow()
                }
                return@post
            }
            ottId = next
            ottTitle = title
            if (foreground == OTT) showOtt()
        }
    }
    private fun showOtt() {
        val id = ottId ?: return
        show("ott:" + id, "ott", ottTitle ?: "OTT Navigator")
    }
    /** Own player: evidence of an explicit opening request, not of a rendered filter. */
    fun localOpen(ctx: Context) {
        val app = ctx.applicationContext
        main.post {
            if (context == null) {
                context = app
                endpoint = runCatching { healthUrl(Config(app).vpsBase) }.getOrNull()
            }
            show("ape:" + UUID.randomUUID().toString(), "ape", "Reproductor APE")
        }
    }
    fun localClose() {
        main.post {
            if (currentKind == "ape") { gate.leave(); clearWindow() }
        }
    }
    fun stop() {
        main.post {
            OttMediaEvidence.listener = null
            ottId = null; ottTitle = null; foreground = ""
            gate.leave(); clearWindow(); context = null; endpoint = null
        }
    }
    private fun dp(ctx: Context, v: Int): Int =
        (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    private fun show(key: String, kind: String, title: String) {
        val ctx = context ?: return
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(ctx)) return
        val w = gate.open(key, SystemClock.uptimeMillis()) ?: return
        clearWindow()
        currentGeneration = w.generation
        currentKind = kind
        currentTitle = title.replace(Regex("[\\p{Cntrl}]"), " ").trim().take(70)
        apiLabel = "API HTTPS: comprobando"
        apiColor = Color.LTGRAY
        val manager = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val v = TextView(ctx).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10))
            maxLines = 6
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(ctx, 28); y = dp(ctx, 28)
            setTitle("APE-Zap-OSD-10s")
        }
        try {
            manager.addView(v, params)
            view = v; wm = manager
            render()
        } catch (_: Throwable) {
            runCatching { manager.removeView(v) }
            return
        }
        val close = Runnable {
            if (gate.expire(w.generation, SystemClock.uptimeMillis())) clearWindow()
        }
        timer = close
        main.postAtTime(close, w.deadline)
        verifyApi(w.generation)
    }
    private fun render() {
        val ctx = context ?: return
        val v = view ?: return
        val mode = runCatching {
            val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            dm.getDisplay(Display.DEFAULT_DISPLAY)?.mode
        }.getOrNull()
        val display = mode?.let {
            "Pantalla: " + it.physicalWidth + "x" + it.physicalHeight + " / " +
                String.format(java.util.Locale.ROOT, "%.2f Hz", it.refreshRate)
        } ?: "Pantalla: N/D"
        val observed = if (currentKind == "ott")
            "OTT: cambio de medio observado\nVideo APE: sin verificar"
        else "APE local: apertura solicitada\nEfectos y FPS: sin verificar"
        v.text = "APE  |  LIVE OSD\n" + currentTitle + "\n" + apiLabel + "\n" + observed + "\n" + display
        v.maxLines = 6
        v.background = GradientDrawable().apply {
            setColor(Color.rgb(15, 23, 42))
            cornerRadius = dp(ctx, 9).toFloat()
            setStroke(dp(ctx, 2), apiColor)
        }
    }
    private fun verifyApi(generation: Long) {
        val url = endpoint ?: run {
            updateApi(generation, false)
            return
        }
        val c = client.newCall(Request.Builder().url(url).get().build())
        request = c
        c.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                main.post { updateApi(generation, false) }
            }
            override fun onResponse(call: Call, response: Response) {
                val ok = response.use { r ->
                    runCatching {
                        if (!r.isSuccessful) false else {
                            val data = JSONObject(r.peekBody(1024).string())
                            data.optString("schema") == "ape.ott.osd.health/1" &&
                                data.optBoolean("ready", false)
                        }
                    }.getOrDefault(false)
                }
                main.post { updateApi(generation, ok) }
            }
        })
    }
    private fun updateApi(generation: Long, ok: Boolean) {
        if (!gate.active(generation, SystemClock.uptimeMillis()) ||
            generation != currentGeneration || view == null) return
        apiLabel = if (ok) "API HTTPS: respuesta verificada" else "API HTTPS: sin confirmacion"
        // Amber is intentional: API success alone never certifies video optimization.
        apiColor = if (ok) Color.rgb(245, 158, 11) else Color.LTGRAY
        render()
    }
    private fun clearWindow() {
        timer?.let { main.removeCallbacks(it) }; timer = null
        request?.cancel(); request = null
        view?.let { v -> runCatching { wm?.removeViewImmediate(v) } }
        view = null; wm = null; currentKind = ""; currentGeneration = 0L
    }
}

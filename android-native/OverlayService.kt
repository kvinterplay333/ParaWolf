package com.parawolf.app

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.IBinder
import android.provider.Settings
import android.view.View
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private var bubble: TextView? = null
    private var panel: LinearLayout? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var capturing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        when (intent?.action) {
            "SHOW_WORDS" -> showWords(intent.getStringArrayListExtra("words") ?: arrayListOf())
            "HIDE_PANEL" -> removePanel()
            else -> showBubble()
        }
        return START_NOT_STICKY
    }

    private fun params(w: Int, h: Int, gravity: Int, x: Int, y: Int) =
        WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply { this.gravity = gravity; this.x = x; this.y = y }

    private fun showBubble() {
        if (bubble != null) return
        val v = TextView(this).apply {
            text = "🔎"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(0xDD303F70.toInt())
            setPadding(18, 12, 18, 12)
            setOnClickListener {
                if (capturing) return@setOnClickListener
                if (ScreenCaptureService.active) {
                    capturing = true
                    removePanel()
                    bubble?.visibility = View.INVISIBLE
                    ScreenCaptureService.requestSnapshot {
                        capturing = false
                        bubble?.visibility = View.VISIBLE
                        openApp()
                    }
                } else openApp()
            }
        }
        bubble = v
        wm.addView(v, params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END, 12, 90))
    }

    private fun openApp() {
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        launch?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (launch != null) startActivity(launch)
    }

    private fun showWords(words: ArrayList<String>) {
        showBubble()
        removePanel()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 12, 14, 12)
            setBackgroundColor(0xCC10182B.toInt())
        }
        val title = TextView(this).apply {
            text = "ParaWolf · найдено"
            textSize = 13f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
        box.addView(title)
        val close = TextView(this).apply {
            text = "Скрыть ×"; setTextColor(Color.WHITE); setPadding(0, 8, 0, 8)
            setOnClickListener { removePanel() }
        }
        box.addView(close)
        val palette = intArrayOf(0xFF75D9FF.toInt(),0xFF8FE3B0.toInt(),0xFFFFD166.toInt(),0xFFFF91C8.toInt(),0xFFB7A1FF.toInt(),0xFFFF9F78.toInt())
        words.take(12).forEachIndexed { i, word ->
            box.addView(TextView(this).apply {
                text = "●  $word"
                textSize = 16f
                setTextColor(palette[i % palette.size])
                setPadding(0, 5, 0, 5)
            })
        }
        val p = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END, 12, 150)
        panel = box
        panelParams = p
        wm.addView(box, p)
    }

    private fun removePanel() {
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel = null
    }

    override fun onDestroy() {
        removePanel()
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        bubble = null
        super.onDestroy()
    }
}

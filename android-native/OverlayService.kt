package com.parawolf.app

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.widget.Toast
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import kotlin.math.min
import kotlin.math.max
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
    private var selector: View? = null
    private var highlights: View? = null
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var destroyed = false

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
                if (ScreenCaptureService.active) selectRegion() else openApp()
            }
        }
        v.setOnLongClickListener { removeHighlights(); removePanel(); v.text = "🔎"; true }
        bubble = v
        wm.addView(v, params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END, 12, 90))
    }

    private fun removeHighlights() {
        highlights?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        highlights = null
    }

    private fun removeSelector() {
        selector?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        selector = null
    }

    private fun screenSize(): Pair<Int, Int> {
        val dm = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        return dm.widthPixels to dm.heightPixels
    }

    private fun selectRegion() {
        if (selector != null) return
        removeHighlights()
        removePanel()
        bubble?.visibility = View.INVISIBLE
        val v = object : View(this) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            private var x0 = 0f
            private var y0 = 0f
            private var x1 = 0f
            private var y1 = 0f
            private var drawing = false
            private val d = resources.displayMetrics.density
            private fun selection() = RectF(min(x0,x1),min(y0,y1),max(x0,x1),max(y0,y1))
            override fun onDraw(canvas: Canvas) {
                val r = selection()
                paint.style = Paint.Style.FILL
                paint.color = 0x66000000
                if (!drawing) canvas.drawColor(paint.color) else {
                    canvas.drawRect(0f,0f,width.toFloat(),r.top,paint)
                    canvas.drawRect(0f,r.bottom,width.toFloat(),height.toFloat(),paint)
                    canvas.drawRect(0f,r.top,r.left,r.bottom,paint)
                    canvas.drawRect(r.right,r.top,width.toFloat(),r.bottom,paint)
                    paint.color = 0xff6ee7b7.toInt(); paint.style = Paint.Style.STROKE; paint.strokeWidth = 3*d
                    canvas.drawRect(r,paint); paint.style = Paint.Style.FILL
                }
                paint.color = 0xdd10182b.toInt()
                canvas.drawRect(0f,0f,width.toFloat(),64*d,paint)
                paint.color = Color.WHITE; paint.textSize = 14*d
                canvas.drawText("Обведи поле с буквами",12*d,24*d,paint)
                paint.textSize = 13*d
                canvas.drawText("Веди от угла до угла",12*d,46*d,paint)
                paint.color = 0xfffca5a5.toInt(); canvas.drawText("Отмена ×",width-83*d,24*d,paint)
            }
            override fun onTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        if (event.y < 64*d && event.x > width-90*d) { removeSelector(); bubble?.visibility = View.VISIBLE; return true }
                        x0=event.x; y0=event.y; x1=x0; y1=y0; drawing=true; invalidate(); return true
                    }
                    MotionEvent.ACTION_MOVE -> { x1=event.x; y1=event.y; invalidate(); return true }
                    MotionEvent.ACTION_UP -> {
                        x1=event.x; y1=event.y
                        val r=selection()
                        if (r.width()<32*d || r.height()<32*d) { drawing=false; invalidate(); return true }
                        val loc=IntArray(2); getLocationOnScreen(loc)
                        val area=Rect((r.left+loc[0]).toInt(),(r.top+loc[1]).toInt(),(r.right+loc[0]).toInt(),(r.bottom+loc[1]).toInt())
                        val (sw,sh)=screenSize()
                        removeSelector()
                        analyze(area,sw,sh)
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> { removeSelector(); bubble?.visibility = View.VISIBLE; return true }
                }
                return true
            }
        }
        try {
            wm.addView(v, params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, Gravity.TOP or Gravity.LEFT, 0, 0))
            selector=v
        } catch (_: Exception) { bubble?.visibility = View.VISIBLE; Toast.makeText(this,"Не удалось открыть выделение",Toast.LENGTH_SHORT).show() }
    }

    private fun analyze(area: Rect, sw: Int, sh: Int) {
        val prefs = getSharedPreferences("parawolf",0)
        val source=prefs.getString("source","builtin") ?: "builtin"
        val turns=prefs.getBoolean("turns",true)
        val rows=prefs.getInt("rows",0); val cols=prefs.getInt("cols",0)
        val minLength=prefs.getInt("minLength",3)
        val language=prefs.getString("language","ru") ?: "ru"
        capturing=true
        ScreenCaptureService.requestRegion(area, sw, sh) { bitmap, error ->
            if (destroyed) { bitmap?.recycle(); return@requestRegion }
            if (bitmap == null) { capturing=false; bubble?.visibility=View.VISIBLE; status(error ?: "Нет кадра"); return@requestRegion }
            bubble?.text="OCR…"; bubble?.visibility=View.VISIBLE
            worker.execute {
                val result = runCatching { RegionSolver.solve(applicationContext, bitmap, source, turns, rows, cols, minLength, language) }
                bitmap.recycle()
                main.post {
                    if (destroyed || !ScreenCaptureService.active) return@post
                    capturing=false
                    result.onSuccess { found ->
                        if (screenSize() != (sw to sh)) { status("Экран повернулся. Выдели поле снова."); return@onSuccess }
                        val shown=drawMatches(area,found)
                        val message="Буквы: "+found.recognized+"/"+(found.rows*found.columns)+" · слов: "+found.matches.size+" · подсвечено: "+shown + if(found.limited) " (лимит поиска)" else ""
                        status(message)
                    }.onFailure { status(it.message ?: "Не удалось распознать область") }
                }
            }
        }
    }

    private fun status(message: String) {
        bubble?.text="🔎"
        bubble?.visibility=View.VISIBLE
        Toast.makeText(this,message,Toast.LENGTH_LONG).show()
    }

    private fun drawMatches(area: Rect, result: RegionSolver.Result): Int {
        removeHighlights()
        if (result.matches.isEmpty()) return 0
        // Show non-overlapping longer paths first, to keep a full dictionary legible.
        val occupied=HashSet<Rect>()
        val chosen=if(result.matches.size<=15) result.matches else result.matches.filter { match ->
            if(match.cells.any{it in occupied}) false else {occupied.addAll(match.cells);true}
        }.take(40)
        val colors=intArrayOf(0xff32d583.toInt(),0xff60a5fa.toInt(),0xfffbbf24.toInt(),0xffe879f9.toInt(),0xfffb7185.toInt())
        val v=object : View(this) {
            private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(canvas: Canvas) {
                val pos=IntArray(2); getLocationOnScreen(pos)
                canvas.save(); canvas.translate((area.left-pos[0]).toFloat(),(area.top-pos[1]).toFloat())
                for ((i, match) in chosen.withIndex()) {
                    val color=colors[i % colors.size]; paint.color=color; paint.alpha=140
                    paint.style=Paint.Style.STROKE; paint.strokeCap=Paint.Cap.ROUND
                    paint.strokeWidth=match.cells.minOf { it.height() }.toFloat()*.85f
                    for((a,b) in match.cells.zipWithNext()) canvas.drawLine(a.exactCenterX(),a.exactCenterY(),b.exactCenterX(),b.exactCenterY(),paint)
                    paint.alpha=255; paint.strokeWidth=3f
                    for (box in match.cells) canvas.drawRoundRect(RectF(box),5f,5f,paint)
                }
                canvas.restore()
            }
        }
        val lp=params(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT,Gravity.TOP or Gravity.LEFT,0,0)
        lp.flags=lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        lp.alpha=.68f
        try { wm.addView(v,lp); highlights=v } catch (_: Exception) { status("Не удалось создать подсветку"); return 0 }
        return chosen.size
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
        destroyed=true
        removeSelector(); removeHighlights(); worker.shutdownNow()
        removePanel()
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        bubble = null
        super.onDestroy()
    }
}

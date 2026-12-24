package com.parawolf.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.max
import kotlin.math.min

object RegionSolver {
    data class Letter(val char: Char, val box: Rect) {
        val x get() = box.exactCenterX()
        val y get() = box.exactCenterY()
    }
    data class Match(val word: String, val cells: List<Rect>)
    data class Result(val matches: List<Match>, val rows: Int, val columns: Int, val dictionarySize: Int, val limited: Boolean, val recognized: Int)
    private data class Axis(val centers: List<Float>, val step: Float)
    private val russian = "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ"
    private val english = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private fun median(values: List<Float>): Float = values.sorted()[values.size/2]

    fun solve(context: Context, bitmap: Bitmap, source: String, turns: Boolean, rows: Int, cols: Int, minLength: Int, languageCode: String = "ru"): Result {
        val root = File(context.filesDir, "ocr-v1")
        val dir = File(root,"tessdata").apply { mkdirs() }
        val language = if(languageCode=="en") "eng" else "rus"
        val alphabet = if(languageCode=="en") english else russian
        val file = File(dir,"$language.traineddata")
        if (!file.exists() || file.length()==0L) {
            val temp=File(dir,"$language.tmp")
            context.assets.open("tessdata/$language.traineddata").use { input -> temp.outputStream().use { input.copyTo(it) } }
            check(temp.renameTo(file)) { "Не удалось подготовить OCR" }
        }
        val api=TessBaseAPI()
        val seed=mutableListOf<Letter>()
        try {
            check(api.init(root.absolutePath,language,TessBaseAPI.OEM_LSTM_ONLY)) { "Не удалось запустить OCR" }
            api.setVariable(TessBaseAPI.VAR_CHAR_WHITELIST,alphabet)
            // Disable lexical correction: adjacent letters in the grid are not words.
            api.setVariable("load_system_dawg","0")
            api.setVariable("load_freq_dawg","0")
            val explicit = rows in 2..25 && cols in 2..25
            if (!explicit) {
                api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
                api.setImage(bitmap)
                api.getUTF8Text()
                api.resultIterator?.let { iterator ->
                    try {
                        val level=TessBaseAPI.PageIteratorLevel.RIL_SYMBOL
                        iterator.begin()
                        do {
                            val symbol=single(iterator.getUTF8Text(level),alphabet)
                            val box=iterator.getBoundingRect(level)
                            if(symbol!=null && box!=null && box.width()>0 && box.height()>0) seed.add(Letter(symbol,Rect(box)))
                        } while(iterator.next(level))
                    } finally { iterator.delete() }
                }
            }
            val xs:Axis
            val ys:Axis
            if(explicit) {
                xs=Axis((0 until cols).map{(it+.5f)*bitmap.width/cols},bitmap.width.toFloat()/cols)
                ys=Axis((0 until rows).map{(it+.5f)*bitmap.height/rows},bitmap.height.toFloat()/rows)
            } else {
                require(seed.size>=6) { "Не удалось определить сетку. Укажи число строк и столбцов в ParaWolf." }
                val glyph=median(seed.map{it.box.height().toFloat()})
                val filtered=seed.filter{it.box.height().toFloat() in (glyph*.4f)..(glyph*2.1f)}
                xs=axis(filtered.map{it.x},glyph*.55f,bitmap.width)
                ys=axis(filtered.map{it.y},glyph*.55f,bitmap.height)
            }
            require(xs.centers.size*ys.centers.size<=625) { "Сетка слишком большая. Укажи до 25×25 клеток." }
            val boxes=Array(ys.centers.size*xs.centers.size){Rect()}
            val grid=Array(ys.centers.size){CharArray(xs.centers.size){'?'}}
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_CHAR)
            for(y in ys.centers.indices) for(x in xs.centers.indices) {
                if(Thread.currentThread().isInterrupted) error("Распознавание остановлено")
                val cx=xs.centers[x]; val cy=ys.centers[y]
                val box=Rect((cx-xs.step*.47f).roundToInt().coerceIn(0,bitmap.width-1),
                    (cy-ys.step*.47f).roundToInt().coerceIn(0,bitmap.height-1),
                    (cx+xs.step*.47f).roundToInt().coerceIn(1,bitmap.width),
                    (cy+ys.step*.47f).roundToInt().coerceIn(1,bitmap.height))
                if(box.width()<4 || box.height()<4) continue
                boxes[y*xs.centers.size+x]=box
                val previous=seed.filter{abs(it.x-cx)<xs.step*.45f && abs(it.y-cy)<ys.step*.45f}.minByOrNull{abs(it.x-cx)+abs(it.y-cy)}?.char
                val prepared=prepare(bitmap,box)
                try {
                    api.setImage(prepared)
                    val char=single(api.getUTF8Text(),alphabet)
                    val confidence=api.meanConfidence()
                    grid[y][x]=if(char!=null && confidence>=35) char else previous ?: if(char!=null && confidence>=25) char else '?'
                } finally { prepared.recycle() }
            }
            val count=grid.sumOf{row->row.count{it!='?'}}
            require(count>=4) { "Слишком мало распознанных букв. Выдели поле точнее." }
            val tokens=Regex("[^\\s,;]+")
            fun scan(lines:Sequence<String>)=WordTrie.search(grid,lines.flatMap{line->tokens.findAll(line).map{it.value}},turns,minLength)
            val hits=if(source=="builtin") {
                context.assets.open("wordlists/$languageCode.txt").bufferedReader(Charsets.UTF_8).useLines{scan(it)}
            } else {
                val dictionary=File(context.filesDir,if(source=="custom") "custom-words.txt" else "pasted-words.txt")
                require(dictionary.isFile) {"Словарь не загружен"}
                dictionary.bufferedReader(Charsets.UTF_8).useLines{scan(it)}
            }
            return Result(hits.hits.map{hit->Match(hit.word,hit.path.map{boxes[it]})},grid.size,grid[0].size,hits.dictionarySize,hits.limited,count)
        } finally { api.recycle() }
    }

    private fun single(text:String?,alphabet:String):Char? {
        val s=text.orEmpty().uppercase(java.util.Locale.ROOT).filter{it in alphabet}
        return s.singleOrNull()?.let{if(it=='Ё') 'Е' else it}
    }

    // Merge letter centers across rows/columns, fill missing regular positions.
    private fun axis(values:List<Float>, tolerance:Float, extent:Int):Axis {
        require(values.size>=3) {"Не удалось определить размеры сетки. Укажи их вручную."}
        val groups=mutableListOf<MutableList<Float>>()
        for(v in values.sorted()) {
            val last=groups.lastOrNull()
            if(last!=null && abs(last.average().toFloat()-v)<tolerance) last.add(v)
            else groups.add(mutableListOf(v))
        }
        val repeated=groups.filter{it.size>=2}
        val centers=(if(repeated.size>=3) repeated else groups).map{median(it)}
        require(centers.size in 2..25) {"Размер сетки не определён. Укажи строки и столбцы."}
        val step=median(centers.zipWithNext{a,b->b-a})
        require(step>=5f) {"Не удалось разделить клетки"}
        val result=mutableListOf<Float>()
        for(c in centers) {
            if(result.isNotEmpty()){
                val last=result.last()
                val gap=((c-last)/step).roundToInt().coerceIn(1,8)
                for(i in 1 until gap)result.add(last+step*i)
            }
            result.add(c)
        }
        require(result.size in 2..25 && result.first()>=0 && result.last()<extent) {"Укажи размер поля вручную"}
        return Axis(result,step)
    }

    // Contrast enhancement per cell: crop interior, scale, invert dark backgrounds,
    // threshold with Otsu and surround glyph with a white margin.
    private fun prepare(bitmap:Bitmap,box:Rect):Bitmap {
        val mx=max(1,(box.width()*.09f).roundToInt()); val my=max(1,(box.height()*.09f).roundToInt())
        val inset=Rect(box).apply{if(width()>2*mx+2 && height()>2*my+2) inset(mx,my)}
        val crop=Bitmap.createBitmap(bitmap,inset.left,inset.top,inset.width(),inset.height())
        val scale=72f/max(crop.width,crop.height)
        val w=max(1,(crop.width*scale).roundToInt()); val h=max(1,(crop.height*scale).roundToInt())
        val scaled=Bitmap.createScaledBitmap(crop,w,h,true)
        val pixels=IntArray(w*h); scaled.getPixels(pixels,0,w,0,0,w,h)
        val gray=IntArray(pixels.size){i-> val p=pixels[i];(Color.red(p)*299+Color.green(p)*587+Color.blue(p)*114)/1000}
        var edge=0L;var n=0
        for(y in 0 until h)for(x in 0 until w)if(x==0||y==0||x==w-1||y==h-1){edge+=gray[y*w+x];n++}
        if(edge/max(1,n)<128)for(i in gray.indices)gray[i]=255-gray[i]
        val hist=IntArray(256); gray.forEach{hist[it]++}
        var total=0L; for(i in 0..255)total+=i.toLong()*hist[i]
        var background=0;var sum=0L;var best=-1.0;var threshold=127
        for(i in 0..255){
            background+=hist[i];if(background==0)continue
            val foreground=gray.size-background;if(foreground==0)break
            sum+=i.toLong()*hist[i]
            val delta=sum.toDouble()/background-(total-sum).toDouble()/foreground
            val variance=background.toDouble()*foreground*delta*delta
            if(variance>best){best=variance;threshold=i}
        }
        val out=IntArray(96*96){Color.WHITE}
        val ox=(96-w)/2;val oy=(96-h)/2
        for(y in 0 until h)for(x in 0 until w)out[(y+oy)*96+x+ox]=if(gray[y*w+x]<=threshold)Color.BLACK else Color.WHITE
        if(scaled!==crop)scaled.recycle()
        if(crop!==bitmap)crop.recycle()
        return Bitmap.createBitmap(out,96,96,Bitmap.Config.ARGB_8888)
    }
}

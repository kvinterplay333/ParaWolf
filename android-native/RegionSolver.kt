package com.parawolf.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlin.math.abs
import kotlin.math.max

object RegionSolver {
    data class Letter(val char: Char, val box: Rect) {
        val x get() = box.exactCenterX()
        val y get() = box.exactCenterY()
    }
    data class Match(val word: String, val cells: List<Rect>)
    data class Result(val matches: List<Match>, val rows: Int, val columns: Int)

    private fun normalize(s: String) = s.uppercase(java.util.Locale.ROOT).replace('Ё','Е').filter { it in 'А'..'Я' || it in 'A'..'Z' }
    private fun median(values: List<Float>): Float = values.sorted()[values.size / 2]

    fun solve(context: Context, bitmap: Bitmap, words: List<String>): Result {
        val root = File(context.filesDir, "ocr-v1")
        val dir = File(root, "tessdata").apply { mkdirs() }
        for (lang in listOf("rus", "eng")) {
            val file = File(dir, "$lang.traineddata")
            if (!file.exists() || file.length() == 0L) {
                val temp = File(dir, "$lang.tmp")
                context.assets.open("tessdata/$lang.traineddata").use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                check(temp.renameTo(file)) { "Не удалось подготовить OCR" }
            }
        }
        val api = TessBaseAPI()
        val letters = mutableListOf<Letter>()
        try {
            val joined = words.joinToString("").uppercase(java.util.Locale.ROOT)
            val language = if (joined.any { it in 'А'..'Я' || it == 'Ё' } && !joined.any { it in 'A'..'Z' }) "rus" else if (joined.any { it in 'A'..'Z' } && !joined.any { it in 'А'..'Я' || it == 'Ё' }) "eng" else "rus+eng"
            check(api.init(root.absolutePath, language, TessBaseAPI.OEM_LSTM_ONLY)) { "Не удалось запустить OCR" }
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
            api.setVariable(TessBaseAPI.VAR_CHAR_WHITELIST, "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯABCDEFGHIJKLMNOPQRSTUVWXYZ")
            api.setImage(bitmap)
            api.getUTF8Text()
            val iterator = api.resultIterator
            if (iterator != null) {
                try {
                    val level = TessBaseAPI.PageIteratorLevel.RIL_SYMBOL
                    iterator.begin()
                    do {
                        val symbol = normalize(iterator.getUTF8Text(level) ?: "")
                        val box = iterator.getBoundingRect(level)
                        if (symbol.length == 1 && box != null && box.width() > 0 && box.height() > 0) letters.add(Letter(symbol[0], Rect(box)))
                    } while (iterator.next(level))
                } finally { iterator.delete() }
            }
        } finally { api.recycle() }
        return find(letters, words)
    }

    // Geometrically cluster symbol centers rather than assuming OCR returns ordered lines.
    fun find(letters: List<Letter>, words: List<String>): Result {
        require(letters.size >= 9) { "Мало букв. Выдели только поле целиком." }
        val height = median(letters.map { it.box.height().toFloat() })
        val usable = letters.filter { it.box.height() >= height * .45f && it.box.height() <= height * 2f }
        val rows = mutableListOf<MutableList<Letter>>()
        for (letter in usable.sortedBy { it.y }) {
            val row = rows.lastOrNull()
            if (row != null && abs(row.map { it.y }.average().toFloat() - letter.y) < height * .6f) row.add(letter)
            else rows.add(mutableListOf(letter))
        }
        val valid = rows.filter { it.size >= 3 }.map { it.sortedBy { cell -> cell.x } }
        require(valid.size >= 3) { "Не удалось определить строки. Обведи всю сетку без текста вокруг." }
        val widths = valid.groupingBy { it.size }.eachCount()
        val commonWidth = widths.maxWithOrNull(compareBy<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })!!.key
        val reference = valid.filter { it.size == commonWidth }
        val columns = (0 until commonWidth).map { col -> median(reference.map { it[col].x }) }
        val dx = median(columns.zipWithNext { a,b -> b-a })
        val rowCenters = valid.map { row -> row.map { it.y }.average().toFloat() }
        val dy = median(rowCenters.zipWithNext { a,b -> b-a })
        require(dx > 0 && dy > 0 && commonWidth in 3..40) { "Не удалось определить столбцы." }
        val grid = mutableListOf<Array<Letter?>>()
        var lastY: Float? = null
        for ((i, row) in valid.withIndex()) {
            val y = rowCenters[i]
            lastY?.let { previous ->
                val gap = ((y-previous)/dy).kotlinRound()
                repeat((gap-1).coerceIn(0, 10)) { grid.add(arrayOfNulls(commonWidth)) }
            }
            lastY = y
            val cells = arrayOfNulls<Letter>(commonWidth)
            for (letter in row) {
                val col = columns.indices.minByOrNull { abs(columns[it]-letter.x) }!!
                if (abs(columns[col]-letter.x) <= dx * .43f) {
                    val previous = cells[col]
                    if (previous == null || abs(columns[col]-letter.x) < abs(columns[col]-previous.x)) cells[col] = letter
                }
            }
            grid.add(cells)
        }
        val dirs = listOf(-1 to -1,-1 to 0,-1 to 1,0 to -1,0 to 1,1 to -1,1 to 0,1 to 1)
        val matches = mutableListOf<Match>()
        for (raw in words.map(::normalize).filter { it.length >= 2 }.distinct()) {
            var match: List<Rect>? = null
            search@ for (y in grid.indices) for (x in columns.indices) for ((vy,vx) in dirs) {
                val boxes = mutableListOf<Rect>()
                for (i in raw.indices) {
                    val letter = grid.getOrNull(y + vy*i)?.getOrNull(x + vx*i)
                    if (letter == null || letter.char != raw[i]) break
                    boxes.add(letter.box)
                }
                if (boxes.size == raw.length) { match = boxes; break@search }
            }
            match?.let { matches.add(Match(raw, it)) }
        }
        return Result(matches, grid.size, commonWidth)
    }
    private fun Float.kotlinRound() = kotlin.math.round(this).toInt()
}

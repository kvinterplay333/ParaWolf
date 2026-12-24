package com.parawolf.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.media.projection.MediaProjectionManager
import android.media.projection.MediaProjectionConfig
import android.os.Build
import java.io.File
import android.provider.Settings
import androidx.activity.result.ActivityResult
import com.getcapacitor.*
import com.getcapacitor.annotation.ActivityCallback
import com.getcapacitor.annotation.CapacitorPlugin

@CapacitorPlugin(name = "ParaWolfOverlay")
class ParaWolfPlugin : Plugin() {
    @PluginMethod fun enableOverlay(call: PluginCall) {
        try {
            if (!Settings.canDrawOverlays(context)) {
                startActivityForResult(call, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName)), "overlayPermissionResult")
            } else { startOverlayService(); call.resolve() }
        } catch (e: Exception) { call.reject("Не удалось открыть настройки: " + e.message) }
    }
    @ActivityCallback private fun overlayPermissionResult(call: PluginCall?, result: ActivityResult) {
        if (call == null) return
        try {
            if (Settings.canDrawOverlays(context)) { startOverlayService(); call.resolve() }
            else call.reject("В настройках Android выбери ParaWolf и разреши отображение поверх других приложений")
        } catch (e: Exception) { call.reject(e.message ?: "Не удалось открыть окно") }
    }
    // Large dictionaries are streamed to private files in bounded bridge calls, not Intents/preferences.
    @PluginMethod fun saveWordsChunk(call: PluginCall) {
        try {
            val kind=call.getString("kind") ?: "custom"
            require(kind=="custom" || kind=="pasted")
            val text=call.getString("text") ?: ""
            require(text.length<=32768) { "Слишком большой блок словаря" }
            val temp=File(context.filesDir,"$kind-words.tmp")
            val target=File(context.filesDir,"$kind-words.txt")
            if(call.getBoolean("first") == true) temp.writeText("",Charsets.UTF_8)
            require(temp.exists()) { "Начни загрузку заново" }
            require(temp.length()+text.toByteArray(Charsets.UTF_8).size<=32L*1024*1024) { "Словарь больше 32 МБ" }
            temp.appendText(text,Charsets.UTF_8)
            if(call.getBoolean("last") == true) {
                require(temp.length()>0) { "Словарь пуст" }
                // POSIX rename replaces the existing file atomically within the same directory.
                check(temp.renameTo(target)) { "Не удалось сохранить словарь" }
            }
            call.resolve()
        } catch(e:Exception) { call.reject(e.message ?: "Не удалось сохранить словарь") }
    }
    @PluginMethod fun dictionaryInfo(call: PluginCall) {
        val file=File(context.filesDir,"custom-words.txt")
        call.resolve(JSObject().apply{put("size",if(file.isFile) file.length() else 0L)})
    }
    @PluginMethod fun clearDictionary(call: PluginCall) {
        File(context.filesDir,"custom-words.txt").delete()
        call.resolve()
    }
    @PluginMethod fun startScreenCapture(call: PluginCall) {
        val source=call.getString("source") ?: "builtin"
        if(source !in listOf("builtin","custom","pasted")) {call.reject("Неизвестный словарь");return}
        if(source!="builtin" && !File(context.filesDir,"$source-words.txt").isFile) {call.reject("Словарь не загружен");return}
        val rows=call.getInt("rows") ?: 0
        val cols=call.getInt("cols") ?: 0
        if(!((rows==0 && cols==0)||(rows in 2..25 && cols in 2..25))) {call.reject("Укажи обе стороны сетки (2–25) или оставь пустыми");return}
        context.getSharedPreferences("parawolf",0).edit()
            .remove("words").remove("autoWords")
            .putString("source",source)
            .putBoolean("turns",call.getBoolean("turns") ?: true)
            .putInt("rows",rows).putInt("cols",cols)
            .putInt("minLength",(call.getInt("minLength") ?: 3).coerceIn(2,15))
            .putString("language",if(call.getString("language")=="en") "en" else "ru")
            .apply()
        if (ScreenCaptureService.active) { call.resolve(); return }
        if (!Settings.canDrawOverlays(context)) { call.reject("Сначала включи окно поверх игры"); return }
        try {
            startOverlayService()
            val manager = context.getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val consent = if (Build.VERSION.SDK_INT >= 34)
                manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            else manager.createScreenCaptureIntent()
            startActivityForResult(call, consent, "screenCaptureResult")
        } catch (e: Exception) { call.reject(e.message ?: "Не удалось запросить захват") }
    }
    @ActivityCallback private fun screenCaptureResult(call: PluginCall?, result: ActivityResult) {
        if (call == null) return
        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            call.reject("Запрос демонстрации экрана отменён"); return
        }
        try {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCaptureService.EXTRA_DATA, result.data)
            }
            if (android.os.Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
            call.resolve()
        } catch (e: Exception) { call.reject(e.message ?: "Не удалось начать захват") }
    }
    @PluginMethod fun captureStatus(call: PluginCall) {
        call.resolve(JSObject().apply {
            put("active", ScreenCaptureService.active)
            put("overlayAllowed", Settings.canDrawOverlays(context))
            put("error", ScreenCaptureService.error)
        })
    }
    @PluginMethod fun takeSnapshot(call: PluginCall) {
        val frame = ScreenCaptureService.takeSnapshot()
        call.resolve(JSObject().apply {
            if (frame != null) put("image", frame)
            put("error", ScreenCaptureService.takeSnapshotError())
        })
    }
    @PluginMethod fun stopScreenCapture(call: PluginCall) {
        context.stopService(Intent(context, ScreenCaptureService::class.java))
        context.stopService(Intent(context, OverlayService::class.java))
        ScreenCaptureService.clearSnapshot()
        call.resolve()
    }
    @PluginMethod fun showWords(call: PluginCall) {
        if (!Settings.canDrawOverlays(context)) { call.reject("Сначала разреши отображение поверх других приложений"); return }
        val words = (call.getArray("words")?.toList<String>() ?: emptyList()).take(30)
        try {
            context.startService(Intent(context, OverlayService::class.java).apply {
                action = "SHOW_WORDS"; putStringArrayListExtra("words", ArrayList(words))
            })
            call.resolve()
        } catch (e: Exception) { call.reject(e.message ?: "Не удалось вывести ответы") }
    }
    @PluginMethod fun returnToGame(call: PluginCall) {
        activity.runOnUiThread { activity.moveTaskToBack(true); call.resolve() }
    }
    private fun startOverlayService() { context.startService(Intent(context, OverlayService::class.java)) }
}

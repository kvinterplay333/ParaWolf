package com.parawolf.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.media.projection.MediaProjectionManager
import android.media.projection.MediaProjectionConfig
import android.os.Build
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
    @PluginMethod fun startScreenCapture(call: PluginCall) {
        val words = call.getArray("words")?.toList<String>() ?: emptyList()
        val autoWords = call.getBoolean("autoWords") ?: false
        if (words.isEmpty() && !autoWords) { call.reject("Введи слова или включи автопоиск по словарю"); return }
        context.getSharedPreferences("parawolf", 0).edit()
            .putString("words", words.joinToString(" "))
            .putBoolean("autoWords", autoWords)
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
        val words = call.getArray("words")?.toList<String>() ?: emptyList()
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

package com.parawolf.app

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.getcapacitor.*

@CapacitorPlugin(name = "ParaWolfOverlay")
class ParaWolfPlugin : Plugin() {
    @PluginMethod
    fun enableOverlay(call: PluginCall) {
        if (!Settings.canDrawOverlays(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
            startActivityForResult(call, intent, "overlayPermissionResult")
            return
        }
        startOverlayService()
        call.resolve()
    }

    @ActivityCallback
    private fun overlayPermissionResult(call: PluginCall, result: ActivityResult) {
        if (Settings.canDrawOverlays(context)) {
            startOverlayService()
            call.resolve()
        } else call.reject("Нужно разрешить отображение поверх других приложений")
    }

    @PluginMethod
    fun showWords(call: PluginCall) {
        if (!Settings.canDrawOverlays(context)) {
            call.reject("Сначала разреши отображение поверх других приложений")
            return
        }
        val words = call.getArray("words")?.toList<String>() ?: emptyList()
        val intent = Intent(context, OverlayService::class.java).apply {
            action = "SHOW_WORDS"
            putStringArrayListExtra("words", ArrayList(words))
        }
        context.startService(intent)
        call.resolve()
    }

    @PluginMethod
    fun hideWords(call: PluginCall) {
        context.startService(Intent(context, OverlayService::class.java).setAction("HIDE_PANEL"))
        call.resolve()
    }

    private fun startOverlayService() {
        context.startService(Intent(context, OverlayService::class.java))
    }
}

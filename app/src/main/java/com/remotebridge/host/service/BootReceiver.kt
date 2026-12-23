package com.remotebridge.host.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * B33 — مستقبل الإقلاع التلقائي: يشغّل خدمة المضيف فور إقلاع الجهاز دون الحاجة لفتح واجهة التطبيق.
 * يضمن بقاء المضيف نشطاً في الخلفية حتى بعد إعادة تشغيل الهاتف، لتحقيق الوصول عن بعد الدائم.
 */
class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "BootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.d(TAG, "تم استقبال حدث الإقلاع: $action")

        when (action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                startHostService(context)
            }
            android.net.ConnectivityManager.CONNECTIVITY_ACTION -> {
                // إعادة الاتصال عند عودة الشبكة
                Log.d(TAG, "حدث تغير في الشبكة — التحقق من حالة المضيف")
            }
            else -> {
                Log.d(TAG, "حدث غير معالج: $action")
            }
        }
    }

    private fun startHostService(context: Context) {
        try {
            val startIntent = Intent(context, HostForegroundService::class.java).apply {
                action = HostForegroundService.ACTION_START
                putExtra(HostForegroundService.EXTRA_SERVER_URL, "")
                putExtra(HostForegroundService.EXTRA_DEVICE_NAME, "جهاز مضيف تلقائي")
            }
            context.startForegroundService(startIntent)
            Log.i(TAG, "✅ تم تشغيل خدمة المضيف تلقائياً بعد الإقلاع")
        } catch (e: Exception) {
            Log.e(TAG, "❌ تعذر تشغيل خدمة المضيف تلقائياً: ${e.message}", e)
        }
    }
}

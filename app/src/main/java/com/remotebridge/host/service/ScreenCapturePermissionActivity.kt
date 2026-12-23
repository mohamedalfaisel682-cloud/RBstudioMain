package com.remotebridge.host.service

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * نشاط شَفّاف لطلب إذن التقاط وبث الشاشة من المستخدم عبر MediaProjection.
 *
 * U-1: يظهر تلميح عربي توضيحي قبل نافذة النظام، لأن كل مقطع تسجيل جديد
 * يحتاج موافقة جديدة ولا يجوز إعادة استخدام توكن مقطع سابق.
 */
class ScreenCapturePermissionActivity : ComponentActivity() {

    private var decided = false

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            HostForegroundService.activeInstance?.startScreenStreamWithIntent(result.data!!)
        } else {
            // U-1: الرفض أو الإلغاء يجب أن يُحرّر المنتظر بدل تعليق سلسلة التسجيل.
            HostForegroundService.activeInstance?.onScreenPermissionDenied()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            // بعد إعادة إنشاء النشاط لا يمكن استئناف طلب الإذن بأمان؛ نُغلق ونحرر المنتظر.
            HostForegroundService.activeInstance?.onScreenPermissionDenied()
            finish()
            return
        }

        // تلميح عربي واضح قبل نافذة موافقة النظام — لكل مقطع على حدة.
        val dialog = AlertDialog.Builder(this)
            .setTitle("مشاركة الشاشة — موافقة لكل مقطع")
            .setMessage(
                "سيظهر الآن طلب النظام للسماح بمشاركة الشاشة.\n\n" +
                    "هذه الموافقة مطلوبة لكل مقطع تسجيل جديد، ولا يمكن إعادة استخدام موافقة سابقة. " +
                    "اضغط «متابعة» ثم اختر «البدء الآن» في نافذة النظام."
            )
            .setPositiveButton("متابعة") { _, _ ->
                decided = true
                launchSystemConsent()
            }
            .setNegativeButton("إلغاء") { _, _ ->
                decided = true
                HostForegroundService.activeInstance?.onScreenPermissionDenied()
                finish()
            }
            .setOnCancelListener {
                if (!decided) {
                    decided = true
                    HostForegroundService.activeInstance?.onScreenPermissionDenied()
                    finish()
                }
            }
            .create()
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()
    }

    private fun launchSystemConsent() {
        try {
            val mediaProjectionManager =
                getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            screenCaptureLauncher.launch(mediaProjectionManager.createScreenCaptureIntent())
        } catch (t: Throwable) {
            HostForegroundService.activeInstance?.onScreenPermissionDenied()
            finish()
        }
    }
}

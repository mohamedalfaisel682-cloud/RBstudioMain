package com.remotebridge.host.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * متلقّي أزرار إجراءات إشعار التسجيل المباشر:
 *  - إيقاف مؤقت / استئناف (PAUSE_RESUME)
 *  - إيقاف وحفظ (STOP_SAVE)
 *  - مشاركة مباشرة عبر نافذة النظام (SHARE)
 */
class RecordingActionReceiver : BroadcastReceiver() {
    companion object {
        private const val TAG = "RecordingReceiver"
        const val ACTION_PAUSE_RESUME = "com.remotebridge.host.recording.PAUSE_RESUME"
        const val ACTION_STOP_SAVE = "com.remotebridge.host.recording.STOP_SAVE"
        const val ACTION_SHARE = "com.remotebridge.host.recording.SHARE"
        const val EXTRA_KIND = "extra_kind"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val kind = intent.getStringExtra(EXTRA_KIND) ?: RecordingEngine.KIND_CAMERA
        Log.i(TAG, "تلقي إجراء تسجيل: $action للنوع: $kind")
        val service = HostForegroundService.activeInstance ?: return

        when (action) {
            ACTION_PAUSE_RESUME -> {
                service.togglePauseRecording(kind)
            }
            ACTION_STOP_SAVE -> {
                service.stopAndSaveRecording(kind)
            }
            ACTION_SHARE -> {
                service.shareRecordingFile(kind)
            }
        }
    }
}

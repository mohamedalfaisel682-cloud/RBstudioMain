package com.remotebridge.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * النماذج المشتركة بين الجهازين عبر قناة WebRTC.
 * كلها قابلة للتسلسل إلى JSON عبر kotlinx.serialization.
 */

@Serializable
data class HostInfo(
    val deviceId: String,
    val deviceName: String,
    val online: Boolean = true
)

@Serializable
data class FileItem(
    val id: Long,
    val name: String,
    val size: Long,
    val mimeType: String,
    val dateAdded: Long,
    val bucket: String,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0,
    // 🔧 B11 — المسار المطلق للملف/المجلد (يسهّل سحب المحتوى عبر storage_open من المتحكم)
    val path: String = ""
)

@Serializable
data class SmsMessage(
    val id: Long,
    val threadId: Long,
    val address: String,
    val body: String,
    val date: Long,
    val type: Int,
    val contactName: String? = null
)

@Serializable
data class ContactItem(
    val id: Long,
    val displayName: String,
    val phoneNumbers: List<String>,
    val emails: List<String>
)

@Serializable
data class CallLogItem(
    val id: Long,
    val number: String,
    val date: Long,
    val durationSec: Long,
    val type: Int
)

@Serializable
data class NotificationItem(
    val id: String,
    val packageName: String,
    val title: String,
    val text: String,
    val postTime: Long
)

@Serializable
data class DeviceInfo(
    val deviceName: String,
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val sdkInt: Int,
    val batteryLevel: Int,
    val isCharging: Boolean,
    val storageTotalBytes: Long,
    val storageFreeBytes: Long
)

@Serializable
data class BucketInfo(
    val id: String,
    val name: String
)

/**
 * طلب يُرسله جهاز التحكم إلى الجهاز المضيف عبر قناة البيانات.
 * [id] يُستخدم لمطابقة الطلب مع الرد.
 */
@Serializable
data class BridgeRequest(
    val id: Int,
    val cmd: String,
    val params: JsonObject? = null
)

/**
 * ردّ الجهاز المضيف على طلب جهاز التحكم.
 * [data] يحوي النتائج (قوائم، بيانات وصفية).
 */
@Serializable
data class BridgeResponse(
    val id: Int,
    val ok: Boolean,
    val error: String? = null,
    val data: JsonObject? = null
)

/**
 * أوامر البروتوكول المتفق عليها بين الجهازين.
 */
object Commands {
    const val PING = "ping"
    const val DEVICE_INFO = "device_info"
    // B29 — حالة أذونات المضيف الكاملة في ردّ واحد (استعلام مباشر للوحة بدل الاستدلال)
    const val PERMISSION_STATUS = "permission_status"
    const val STORAGE_BUCKETS = "storage_buckets"
    const val STORAGE_EXPLORE = "storage_explore"
    const val FILE_LIST = "file_list"
    const val FILE_OPEN = "file_open"
    const val FILE_THUMBNAIL = "file_thumbnail"
    const val SMS_LIST = "sms_list"
    const val CONTACTS_LIST = "contacts_list"
    const val CALLS_LIST = "calls_list"
    const val NOTIFICATIONS_LIST = "notifications_list"
    const val START_CAMERA_STREAM = "start_camera_stream"
    const val START_AUDIO_STREAM = "start_audio_stream"
    const val START_SCREEN_STREAM = "start_screen_stream"
    const val STOP_ALL_STREAMS = "stop_all_streams"
    const val STOP_CAMERA_STREAM = "stop_camera_stream"
    const val SWITCH_CAMERA = "switch_camera"
    const val TOGGLE_AUDIO = "toggle_audio"
    const val MEDIA_FOLDERS = "media_folders"
    const val MEDIA_ITEMS = "media_items"
    const val SCREENSHOT = "screenshot"
    const val REC_START = "rec_start"
    const val REC_STOP = "rec_stop"
    const val RECORDINGS_LIST = "recordings_list"
    const val LOCATIONS_GET = "locations_get"
    const val LOCATIONS_CLEAR = "locations_clear"
    // B12 — نقاط المسار: فاصل التسجيل القابل للضبط + أرشيف النقاط الدائم
    const val LOCATIONS_INTERVAL_SET = "locations_interval_set"
    const val LOCATIONS_ARCHIVE_LIST = "locations_archive_list"
    const val LOCATIONS_ARCHIVE_SAVE = "locations_archive_save"
    const val LOCATIONS_ARCHIVE_POINTS = "locations_archive_points"
    const val LOCATIONS_ARCHIVE_RENAME = "locations_archive_rename"
    const val LOCATIONS_ARCHIVE_DELETE = "locations_archive_delete"
    // B4 — تسجيل المكالمات + تدفق الخزنة المشفرة إلى الخادم
    const val CALL_RECORD_SET = "call_record_set"
    const val VAULT_FLUSH = "vault_flush"
    // B8 — نقل محتوى حقيقي للمشغّل والرفع إلى Drive: وفق ملف تخزين كامل المسار، ووفق عنصر خزنة مفكوك التشفير
    const val STORAGE_OPEN = "storage_open"
    const val VAULT_OPEN = "vault_open"
    // ===================== B26 — أوامر الدمج الكامل من واجهة الإنتاج (ApkFull) =====================
    // أُنقلت سلوكياً من واجهة الإنتاج (ولا تعارض ولا تكرار: أسماءُ حصراً بلا تصادمٍ داخل الأساس)
    const val SMS_SEND = "sms_send"
    const val CALL_MAKE = "call_make"
    const val SCREEN_SHOW = "screen_show"
    const val CONTACT_ADD = "contact_add"
    const val MEDIA_ADD = "media_add"
    const val CAPTURE_PHOTO = "capture_photo"
    const val CAPTURE_VIDEO = "capture_video"
    const val RECORD_AUDIO = "record_audio"
    const val SCREEN_SHOT = "screen_shot"
    const val SCREEN_RECORD = "screen_record"
    const val DEVICE_SHUTDOWN = "device_shutdown"
    const val DEVICE_RESET = "device_reset"
    const val COMMAND_SCHEDULE = "command_schedule"
    const val SCHEDULE_LIST = "schedule_list"
    const val SCHEDULE_CANCEL = "schedule_cancel"
    // B30 — مراقبة البطارية والعتاد المباشر + إحصائيات النشاط المتراكم
    const val BATTERY_STATUS = "battery_status"
    const val HARDWARE_STATE = "hardware_state"
    const val ACTIVITY_STATS = "activity_stats"
    const val ACTIVITY_SESSIONS = "activity_sessions"
    // B32 — أوامر التحكم بالنظام والخدمات (واي فاي، طيران، بلوتوث، GPS، بيانات الجوّال، الصوت، السطوع، المصباح، عدم الإزعاج، توفير البطارية، مهلة الشاشة، الدوران التلقائي)
    const val SYS_WIFI_SET = "sys_wifi_set"
    const val SYS_AIRPLANE_SET = "sys_airplane_set"
    const val SYS_BLUETOOTH_SET = "sys_bluetooth_set"
    const val SYS_LOCATION_SET = "sys_location_set"
    const val SYS_MOBILE_DATA_SET = "sys_mobile_data_set"
    const val SYS_SOUND_MODE_SET = "sys_sound_mode_set"
    const val SYS_BRIGHTNESS_SET = "sys_brightness_set"
    const val SYS_FLASHLIGHT_SET = "sys_flashlight_set"
    const val SYS_DND_SET = "sys_dnd_set"
    const val SYS_BATTERY_SAVER_SET = "sys_battery_saver_set"
    const val SYS_SCREEN_TIMEOUT_SET = "sys_screen_timeout_set"
    const val SYS_AUTO_ROTATE_SET = "sys_auto_rotate_set"
    const val SYS_REBOOT = "sys_reboot"
    const val SYS_SHUTDOWN = "sys_shutdown"

    // B36 — أوامر الحساسات والعتاد التفاعلي ثلاثي الأبعاد
    const val HARDWARE_SENSORS_GET = "hardware_sensors_get"
    const val HARDWARE_SENSORS_STREAM = "hardware_sensors_stream"
    const val HARDWARE_SENSORS_STOP = "hardware_sensors_stop"
}

/**
 * معرّفات صناديق التخزين (مجلدات الوسائط).
 */
object Buckets {
    const val IMAGES = "images"
    const val VIDEOS = "videos"
    const val AUDIO = "audio"
    const val DOWNLOADS = "downloads"
    const val DOCUMENTS = "documents"

    val all = listOf(IMAGES, VIDEOS, AUDIO, DOWNLOADS, DOCUMENTS)
}

/**
 * أدوار الجهاز في الشبكة.
 */
enum class Role { Host, Controller }

/**
 * حالة البطارية المباشرة المرسلة من المضيف إلى المتحكم.
 */
@Serializable
data class BatteryStatus(
    val level: Int,
    val isCharging: Boolean,
    val isPlugged: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * حالة عنصر عتاد أو خدمة في لحظة معينة (نشط / غير نشط).
 */
@Serializable
data class HardwareItemState(
    val name: String,
    val label: String,
    val active: Boolean = false,
    val sinceMs: Long = 0,
    val icon: String = ""
)

/**
 * جلسة نشاط متراكمة لعنصر عتاد معين (مدة البدء والانتهاء).
 */
@Serializable
data class ActivitySession(
    val item: String,
    val startMs: Long,
    val endMs: Long = 0,
    val durationSec: Long = 0
)

/**
 * إحصائيات النشاط المتراكمة حسب الفترة الزمنية (ساعة / يوم / أسبوع / شهر).
 */
@Serializable
data class ActivityStats(
    val item: String,
    val period: String, // "hour" | "day" | "week" | "month"
    val periodStartMs: Long,
    val totalDurationSec: Long,
    val sessionCount: Int,
    val lastActiveMs: Long = 0
)

/**
 * ردّ حالة البطارية المفصلة للمتحكم.
 */
@Serializable
data class BatteryStatusResponse(
    val ok: Boolean,
    val level: Int = 0,
    val isCharging: Boolean = false,
    val isPlugged: Boolean = false,
    val timestampMs: Long = 0,
    val error: String? = null
)

/**
 * قراءة مستشعر واحدة مع الطابع الزمني والقيمة المقروءة.
 */
@Serializable
data class SensorReading(
    val sensor: String, // "light", "sound", "accelerometer", "gyroscope", "proximity", "magnetic", "pressure", "humidity"
    val value: Float, // القيمة المقروءة (بالوحدة المناسبة لكل مستشعر)
    val unit: String = "", // "lux", "dB", "m/s²", "rad/s", "cm", "µT", "hPa", "%"
    val timestampMs: Long = System.currentTimeMillis(),
    val active: Boolean = true
)

/**
 * تجميع جميع قراءات الحساسات في لحظة واحدة للإرسال عبر WebRTC DataChannel.
 */
@Serializable
data class SensorData(
    val timestampMs: Long = System.currentTimeMillis(),
    val lightLux: Float = 0f, // شدة الإضاءة المحيطة (lux)
    val soundDb: Float = 0f, // شدة الصوت المحيطة (dB) — بدون استخدام الميكروفون مباشرة إن أمكن
    val accelX: Float = 0f, // تسارع محور X
    val accelY: Float = 0f, // تسارع محور Y
    val accelZ: Float = 0f, // تسارع محور Z
    val gyroX: Float = 0f, // دوارة محور X
    val gyroY: Float = 0f, // دوارة محور Y
    val gyroZ: Float = 0f, // دوارة محور Z
    val proximityCm: Float = 0f, // قرب الجسم (см)
    val magneticUt: Float = 0f, // المجال المغناطيسي (µT)
    val pressureHpa: Float = 0f, // الضغط الجوي (hPa)
    val humidityPct: Float = 0f, // الرطوبة النسبية (%)
    val batteryLevel: Int = 0, // مستوى البطارية (%)
    val isCharging: Boolean = false, // هل الجهاز موصول بالشاحن
    val wifiActive: Boolean = false, // هل الواي فاي نشط
    val mobileDataActive: Boolean = false, // هل بيانات الجوال نشطة
    val bluetoothActive: Boolean = false, // هل البلوتوث نشط
    val flashlightActive: Boolean = false, // هل المصباح الكهربائي نشط
    val cameraFrontActive: Boolean = false, // هل الكاميرا الأمامية نشطة
    val cameraBackActive: Boolean = false, // هل الكاميرا الخلفية نشطة
    val microphoneActive: Boolean = false, // هل الميكروفون نشط
    val screenTouched: Boolean = false, // هل الشاشة تُلمس حالياً
    val touchX: Float = 0f, // إحداثية X لللمس
    val touchY: Float = 0f, // إحداثية Y لللمس
    val mediaVolumePct: Int = 0, // مستوى صوت الوسائط (0-100)
    val activeAppName: String = "", // اسم التطبيق النشط على الشاشة
    val activeAppPackage: String = "" // اسم حزمة التطبيق النشط
)

/**
 * بيانات مستوى صوت الوسائط لموجات المحيط التفاعلية.
 */
@Serializable
data class AudioVolumeData(
    val levelPct: Int, // 0-100
    val timestampMs: Long = System.currentTimeMillis(),
    val color: String = "green" // "green" (<50), "yellow" (50-70), "red" (>70)
)

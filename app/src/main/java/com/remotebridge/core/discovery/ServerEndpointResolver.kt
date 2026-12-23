package com.remotebridge.core.discovery

import android.content.Context
import android.util.Log
import com.remotebridge.core.data.SettingsRepository
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URI

/**
 * موزّع نقاط نهاية خادم الإشارات — يحقق مبدأ «المحلي أولاً» مع احتياط سحابي صريح.
 *
 * الترتيب في النمط الهجين:
 * 1. خادم LAN المكتشف تلقائياً.
 * 2. عنوان الحلقة المحلية 127.0.0.1 (يعمل مع `adb reverse` وخادم داخل الجهاز).
 * 3. عنوان محاكي Android (10.0.2.2).
 * 4. عنوان محلي محفوظ في الإعدادات.
 * 5. عنوان سحابي محفوظ أو افتراضي (احتياط أخير فقط).
 *
 * لا يفرض هذا الموزّع أي اسم مشروع أو مسار مطلق؛ كل القيم تُشتق وقت التشغيل
 * من الإعدادات المحفوظة أو من الشبكة الحالية.
 */
object ServerEndpointResolver {

    private const val TAG = "EndpointResolver"
    private const val DISCOVERY_TIMEOUT_MS = 4_500L
    private const val EMULATOR_HOST_URL = "ws://10.0.2.2:10000/ws"
    /** حلقة محلية: تعمل مع `adb reverse tcp:10000 tcp:10000` أو خادم داخل الجهاز. */
    private const val LOOPBACK_HOST_URL = "ws://127.0.0.1:10000/ws"

    /** يطبّع عنواناً مكتوباً بأي صيغة إلى `ws://` أو `wss://` مع مسار `/ws`. */
    fun normalize(raw: String): String {
        var value = raw.trim()
        if (value.isBlank()) return ""
        value = when {
            value.startsWith("http://", ignoreCase = true) -> "ws://" + value.substring(7)
            value.startsWith("https://", ignoreCase = true) -> "wss://" + value.substring(8)
            value.startsWith("ws://", ignoreCase = true) -> value
            value.startsWith("wss://", ignoreCase = true) -> value
            isLocalEndpoint(value) -> "ws://$value"
            else -> "wss://$value"
        }
        val withoutQuery = value.substringBefore('?')
        if (!withoutQuery.trimEnd('/').endsWith("/ws")) {
            value = value.trimEnd('/') + "/ws"
        }
        return value
    }

    /** يستخرج اسم المضيف من رابط WebSocket أو HTTP. */
    fun hostOf(raw: String): String? {
        if (raw.isBlank()) return null
        val normalized = when {
            raw.startsWith("ws://", ignoreCase = true) -> "http://" + raw.substring(5)
            raw.startsWith("wss://", ignoreCase = true) -> "https://" + raw.substring(6)
            else -> raw
        }
        return try {
            URI(normalized).host?.lowercase()
        } catch (_: Throwable) {
            null
        }
    }

    /** هل العنوان محلي/خاص (LAN أو محاكي أو loopback)؟ */
    fun isLocalEndpoint(raw: String): Boolean {
        val host = hostOf(raw) ?: raw.substringBefore('/').substringBefore(':').lowercase()
        if (host.isBlank()) return false
        if (host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2") return true
        if (host.endsWith(".local")) return true
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { it.toIntOrNull() != null }) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            return a == 10 ||
                (a == 192 && b == 168) ||
                (a == 172 && b in 16..31) ||
                a == 127
        }
        return false
    }

    /** يبني قائمة مرشحات ثابتة (بلا اكتشاف شبكة) من الإعدادات والنمط. */
    fun candidates(storedUrl: String, profile: String, discoveredLocalUrl: String? = null): List<String> {
        val stored = normalize(storedUrl)
        val profileKey = profile.trim().uppercase()
        val result = LinkedHashSet<String>()

        fun addLocalCandidates() {
            discoveredLocalUrl?.let { result.add(normalize(it)) }
            // adb reverse / خادم داخل الجهاز نفسه — قبل المحاكي لأنه المسار الفعلي
            // على أجهزة أندرويد الحقيقية حين تختلف شبكة الهاتف عن شبكة الحاسوب.
            result.add(LOOPBACK_HOST_URL)
            result.add(EMULATOR_HOST_URL)
            if (stored.isNotBlank() && isLocalEndpoint(stored)) result.add(stored)
        }

        when (profileKey) {
            "LOCAL_LAN" -> {
                addLocalCandidates()
                result.add(SettingsRepository.DEFAULT_LOCAL_URL)
                if (stored.isNotBlank()) result.add(stored)
            }
            "RENDER_ONLY" -> {
                if (stored.isNotBlank()) result.add(stored)
                result.add(SettingsRepository.DEFAULT_RENDER_URL)
            }
            "FLY_ONLY" -> {
                if (stored.isNotBlank()) result.add(stored)
                result.add(SettingsRepository.DEFAULT_FLY_URL)
            }
            else -> {
                addLocalCandidates()
                if (stored.isNotBlank()) result.add(stored)
                result.add(SettingsRepository.DEFAULT_RENDER_URL)
                result.add(SettingsRepository.DEFAULT_FLY_URL)
            }
        }

        return result.filter { it.isNotBlank() }.distinct()
    }

    /**
     * يحل قائمة المرشحات مع اكتشاف LAN فعلي (مهلة قصيرة لا تعطّل بدء الخدمة).
     * الاكتشاف يُعطّل تلقائياً في الأنماط السحابية الصريحة.
     */
    suspend fun resolve(context: Context, storedUrl: String, profile: String): List<String> {
        val profileKey = profile.trim().uppercase()
        val discovered = if (profileKey == "RENDER_ONLY" || profileKey == "FLY_ONLY") {
            null
        } else {
            withTimeoutOrNull(DISCOVERY_TIMEOUT_MS) {
                runCatching { LocalDiscoveryManager.discoverLocalServer(context) }
                    .onFailure { Log.w(TAG, "تعذر اكتشاف الخادم المحلي: ${it.message}") }
                    .getOrNull()
            }
        }
        val list = candidates(storedUrl, profileKey, discovered)
        Log.i(TAG, "مرشحات خادم الإشارات (${profileKey}) = ${list.joinToString(" → ")}")
        return list
    }
}

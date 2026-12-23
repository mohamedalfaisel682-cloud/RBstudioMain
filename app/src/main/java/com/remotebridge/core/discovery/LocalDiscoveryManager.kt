package com.remotebridge.core.discovery

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * مدير الاكتشاف التلقائي لخوادم الإشارات المتاحة على الشبكة المحلية (LAN Discovery).
 * يفحص المنافذ والعناوين في النطاق المحلي لإيجاد خادم RemoteBridge دون الحاجة لكتابة الـ IP يدوياً.
 */
object LocalDiscoveryManager {

    private const val TAG = "LocalDiscovery"
    private const val DEFAULT_PORT = 10000
    private const val TIMEOUT_MS = 280
    private const val MAX_PARALLEL_PROBES = 48

    /**
     * يبحث عن عنوان خادم الإشارات في شبكة الـ Wi-Fi الحالية.
     * يعيد رابط WebSocket الجاهز للاتصال (مثل: ws://192.168.1.50:10000/ws) أو null إذا لم يجد.
     */
    suspend fun discoverLocalServer(context: Context): String? = withContext(Dispatchers.IO) {
        val subnetPrefix = getSubnetPrefix(context) ?: "192.168.1"
        Log.i(TAG, "بدء البحث التلقائي بداخل النطاق المحلي: $subnetPrefix.x على المرفأ $DEFAULT_PORT")

        // اختبر الحلقة المحلية أولاً: على جهاز حقيقي موصول بـ USB مع
        // `adb reverse tcp:10000 tcp:10000` يصل الهاتف بخادم الحاسوب رغم اختلاف الشبكتين.
        if (isServerActive("127.0.0.1", DEFAULT_PORT)) {
            Log.i(TAG, "تم العثور على الخادم عبر الحلقة المحلية (adb reverse)")
            return@withContext "ws://127.0.0.1:$DEFAULT_PORT/ws"
        }

        // اختبر العنوان المحلي للمحاكي ثانياً
        if (isServerActive("10.0.2.2", DEFAULT_PORT)) {
            Log.i(TAG, "تم العثور على الخادم بداخل البيئة المحلية للمحاكي (10.0.2.2)")
            return@withContext "ws://10.0.2.2:$DEFAULT_PORT/ws"
        }

        // مسح النطاق المحلي كاملاً (1..254) مع حدّ توازٍ يمنع إغراق مقبس الهاتف
        val semaphore = Semaphore(MAX_PARALLEL_PROBES)
        val deferreds = (1..254).map { host ->
            async {
                semaphore.withPermit {
                    val ip = "$subnetPrefix.$host"
                    if (isServerActive(ip, DEFAULT_PORT)) ip else null
                }
            }
        }

        val results = deferreds.awaitAll().filterNotNull()
        val foundIp = results.firstOrNull()

        if (foundIp != null) {
            Log.i(TAG, "تم اكتشاف الخادم المحلي بنجاح على العنوان: $foundIp")
            "ws://$foundIp:$DEFAULT_PORT/ws"
        } else {
            Log.w(TAG, "لم يتم العثور على خادم محلي نشط بالشبكة")
            null
        }
    }

    private fun isServerActive(ip: String, port: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), TIMEOUT_MS)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun getSubnetPrefix(context: Context): String? {
        // المصدر الأول: عنوان IPv4 الفعلي للشبكة النشطة عبر ConnectivityManager.
        // أدق من WifiInfo (المهجورة) ويعمل على Wi-Fi وEthernet وHotspot معاً.
        try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork
            if (cm != null && network != null) {
                val linkProps = cm.getLinkProperties(network)
                linkProps?.linkAddresses?.forEach { link ->
                    val addr = link.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: return@forEach
                        val parts = host.split(".")
                        if (parts.size == 4) return "${parts[0]}.${parts[1]}.${parts[2]}"
                    }
                }
            }
        } catch (_: Throwable) { }

        // الاحتياط: WifiInfo القديم حين تمنع الصلاحيات قراءة LinkProperties.
        return try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val ipInt = wifiManager?.connectionInfo?.ipAddress ?: return null
            if (ipInt == 0) return null
            val ipBytes = byteArrayOf(
                (ipInt and 0xff).toByte(),
                (ipInt shr 8 and 0xff).toByte(),
                (ipInt shr 16 and 0xff).toByte(),
                (ipInt shr 24 and 0xff).toByte()
            )
            val inetAddress = InetAddress.getByAddress(ipBytes)
            val hostAddress = inetAddress.hostAddress ?: return null
            val parts = hostAddress.split(".")
            if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}" else null
        } catch (e: Exception) {
            null
        }
    }
}

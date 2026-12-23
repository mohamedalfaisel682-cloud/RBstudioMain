package com.remotebridge.core.signaling

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit

enum class SignalingState { Disconnected, Connecting, Connected, Failed }

/**
 * عميل اتصال بخادم الإشارات عبر WebSocket.
 *
 * المسؤوليات:
 * 1. تسجيل الجهاز لدى الخادم بدوره (مضيف/تحكم).
 * 2. إعادة الاتصال تلقائياً مع تراجع أُسّي عند انقطاع الشبكة.
 * 3. استقبال رسائل الإشارات (Offer/Answer/ICE) وتمريرها للمحرك.
 * 4. إبقاء الاتصال حياً عبر رسائل Ping دورية (إضافة لـ Ping المدمج في OkHttp).
 */
class SignalingClient(
    private val url: String,
    private val deviceId: String,
    private val role: String,
    private val deviceName: String,
    private val scope: CoroutineScope,
    private val onMessage: (Signal) -> Unit,
    private val onState: (SignalingState) -> Unit,
    private val storedToken: String? = null,
    fallbackUrls: List<String> = emptyList()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    private var client: OkHttpClient? = null
    private var socket: WebSocket? = null
    private var running = false
    private var attempt = 0
    private var heartbeatJob: Job? = null
    private var connectJob: Job? = null
    private var currentToken: String? = storedToken
    // حرس سباق المقابس: كل محاولة اتصال لها رقم جيل، ولا يؤثر أي حدث
    // (onFailure/onClosed/onMessage) من مقبس قديم في المقبس الأحدث.
    private var socketGeneration = 0
    @Volatile
    private var lastPongAt = 0L
    @Volatile
    private var lastTokenResetAt = 0L

    // قائمة مرشحات مرتبة تنازلياً بالأولوية: المحلي أولاً ثم الاحتياط السحابي.
    // عند فشل مرشح ننتقل للتالي تلقائياً بدل الدوران في حلقة على خادم واحد.
    private val endpoints: List<String> = (listOf(url) + fallbackUrls)
        .map { sanitizeWebSocketUrl(it) }
        .filter { it.isNotBlank() }
        .distinct()
    @Volatile
    private var endpointIndex = 0

    /** العنوان الفعلي المستخدم حالياً (يفيد التشخيص واشتقاق واجهة الويب). */
    val activeUrl: String
        get() = endpoints.getOrElse(endpointIndex) { sanitizeWebSocketUrl(url) }

    private val _state = MutableStateFlow(SignalingState.Disconnected)
    val state: StateFlow<SignalingState> = _state.asStateFlow()

    /**
     * التوكن الحالي للمصادقة مع الخادم
     */
    val token: String? get() = currentToken

    /**
     * يبدأ الاتصال ويُبقيه حياً. آمن للاستدعاء أكثر من مرة.
     */
    fun connect() {
        if (running) return
        running = true
        attempt = 0
        doConnect()
    }

    /**
     * يوقف الاتصال نهائياً ولا يحاول إعادة الاتصال.
     */
    fun disconnect() {
        running = false
        socketGeneration++
        connectJob?.cancel()
        connectJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        val old = socket
        socket = null
        try {
            old?.close(1000, "disconnect")
        } catch (_: Throwable) {
        }
        client = null
        updateState(SignalingState.Disconnected)
    }

    /**
     * يرسل رسالة إشارات إلى الخادم. يعيد false إذا كان الاتصال مغلقاً.
     */
    fun send(signal: Signal): Boolean {
        val socket = this.socket ?: return false
        return try {
            socket.send(json.encodeToString(Signal.serializer(), signal))
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * يرسل رسالة مع تضمين التوكن في Register إذا كان موجوداً.
     */
    fun sendRegister(deviceId: String, role: String, deviceName: String): Boolean {
        val socket = this.socket ?: return false
        return try {
            socket.send(json.encodeToString(Signal.serializer(), Signal.Register(
                deviceId = deviceId,
                role = role,
                deviceName = deviceName,
                token = currentToken
            )))
        } catch (_: Throwable) {
            false
        }
    }

    private fun doConnect() {
        if (!running) return
        updateState(SignalingState.Connecting)
        val generation = ++socketGeneration

        try {
            val sanitizedUrl = activeUrl
            if (sanitizedUrl.isBlank()) {
                Log.e(TAG, "لا يوجد عنوان خادم إشارات صالح — تعذّر بدء الاتصال")
                updateState(SignalingState.Failed)
                if (running) scheduleReconnect()
                return
            }
            val httpClient = OkHttpClient.Builder()
                .pingInterval(10, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.SECONDS) // اتصال دائم
                .connectTimeout(15, TimeUnit.SECONDS)
                .build()
            client = httpClient

            val request = Request.Builder()
                .url(sanitizedUrl)
                .build()

            val listener = object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (generation != socketGeneration) {
                        // مقبس قديم فُتح متأخراً بعد بدء محاولة أحدث — أغلقه بهدوء.
                        try { webSocket.close(1000, "stale") } catch (_: Throwable) {}
                        return
                    }
                    attempt = 0
                    lastPongAt = System.currentTimeMillis()
                    socket = webSocket
                    Log.i(TAG, "اتصل عميل الإشارات بالخادم: $activeUrl (الدور: $role)")
                    // 🔧 كانت الحالة تبقى Connecting رغم نجاح الاتصال، فيظن
                    // مراقب الخدمة أن الاتصال مقطوع ويطلق إعادة اتصال دائمة.
                    updateState(SignalingState.Connected)
                    // سجّل الجهاز فوراً بعد فتح الاتصال مع التوكن إذا كان موجوداً
                    send(Signal.Register(deviceId, role, deviceName, currentToken))
                    startHeartbeat()
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (generation != socketGeneration) return
                    handleMessage(text)
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    if (generation != socketGeneration) return
                    handleMessage(bytes.utf8())
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (generation != socketGeneration) return
                    socket = null
                    heartbeatJob?.cancel()
                    if (running) {
                        updateState(SignalingState.Failed)
                        rotateEndpoint("onFailure")
                        scheduleReconnect()
                    } else {
                        updateState(SignalingState.Disconnected)
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (generation != socketGeneration) return
                    socket = null
                    heartbeatJob?.cancel()
                    if (running) {
                        updateState(SignalingState.Disconnected)
                        rotateEndpoint("onClosed:$code")
                        scheduleReconnect()
                    } else {
                        updateState(SignalingState.Disconnected)
                    }
                }
            }

            val newSocket = httpClient.newWebSocket(request, listener)
            if (generation == socketGeneration) {
                socket = newSocket
            } else {
                try { newSocket.close(1000, "stale") } catch (_: Throwable) {}
            }
        } catch (t: Throwable) {
            if (generation != socketGeneration) return
            socket = null
            heartbeatJob?.cancel()
            if (running) {
                updateState(SignalingState.Failed)
                rotateEndpoint("connect-exception")
                scheduleReconnect()
            }
        }
    }

    /** ينتقل إلى المرشح التالي (إن وجد) ويسجّل الانتقال بوضوح. */
    private fun rotateEndpoint(reason: String) {
        if (endpoints.size <= 1) return
        val previous = activeUrl
        endpointIndex = (endpointIndex + 1) % endpoints.size
        Log.w(TAG, "فشل الاتصال ($reason) — الانتقال من $previous إلى $activeUrl")
    }

    private fun scheduleReconnect() {
        if (!running) return
        // B12 — إلغاء أي إعادة اتصال مجدولة سابقة (منع مهام مزدوجة)
        try { connectJob?.cancel() } catch (_: Throwable) {}
        // تراجع أُسّي: 2s, 4s, 8s, ... بحد أقصى 30s
        val delayMs = (2000L shl attempt.coerceAtMost(4)).coerceAtMost(30_000L)
        attempt++
        Log.d(TAG, "إعادة محاولة الاتصال بـ $activeUrl بعد ${delayMs}ms (المحاولة $attempt)")
        connectJob = scope.launch {
            delay(delayMs)
            doConnect()
        }
    }

    /**
     * B12 — إعادة اتصال فورية حقيقية: تغلق المقبس الحالي (حتى لو كان مفتوحاً
     * لكنه معلّق) وتعيد الاتصال فوراً بدل انتظار التراجع الأُسّي.
     * [rotate] = true ينتقل إلى المرشح التالي (يُستخدم عند نبض ميت).
     */
    fun forceReconnect(rotate: Boolean = false) {
        if (!running) return
        try { connectJob?.cancel() } catch (_: Throwable) {}
        connectJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        attempt = 0
        socketGeneration++
        if (rotate) rotateEndpoint("heartbeat")
        val old = socket
        socket = null
        try { old?.close(1000, "force-reconnect") } catch (_: Throwable) {}
        try { client?.connectionPool?.evictAll() } catch (_: Throwable) {}
        client = null
        doConnect()
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (running) {
                delay(10_000L)
                val current = socket ?: break
                // مراقبة Pong: إن لم يصل أي نشاط من الخادم خلال 35 ثانية
                // فالمقبس نصف مفتوح (شبكة تبدّلت/خادم أُعيد نشره) — أعد الاتصال.
                if (System.currentTimeMillis() - lastPongAt > 35_000L) {
                    Log.w(TAG, "لم يصل نبض من الخادم منذ 35 ثانية — إعادة اتصال فورية مع تبديل المرشح")
                    forceReconnect(rotate = true)
                    break
                }
                try {
                    current.send(json.encodeToString(Signal.serializer(), Signal.Ping(System.currentTimeMillis())))
                } catch (_: Throwable) {
                    forceReconnect(rotate = true)
                    break
                }
            }
        }
    }

    private fun handleMessage(text: String) {
        try {
            val signal = json.decodeFromString(Signal.serializer(), text)
            // أي رسالة من الخادم دليل حياة — تجدد مهلة مراقبة النبض.
            lastPongAt = System.currentTimeMillis()

            // استخراج التوكن من رد التسجيل وتخزينه
            if (signal is Signal.Registered && signal.token != null) {
                currentToken = signal.token
                Log.d(TAG, "تم تحديث توكن الجلسة")
            }

            // خطأ مصادقة من الخادم: نُبطل التوكن المحلي ونعيد التسجيل
            // بتوكن جديد بدل البقاء في حلقة رفض صامتة.
            if (signal is Signal.Error) {
                Log.w(TAG, "خطأ من خادم الإشارات: ${signal.message}")
                if (signal.message.contains("token", ignoreCase = true)) {
                    val now = System.currentTimeMillis()
                    if (now - lastTokenResetAt > 15_000L) {
                        lastTokenResetAt = now
                        currentToken = null
                    }
                    forceReconnect()
                }
            }

            onMessage(signal)
        } catch (_: Throwable) {
            // رسالة غير مفهومة → تجاهلها (الخادم قد يرسل حقولاً إضافية لاحقاً)
        }
    }

    /**
     * يرسل رسالة إشارات إلى الخادم مع تضمين التوكن تلقائياً.
     * يعيد false إذا كان الاتصال مغلقاً.
     */
    fun sendWithToken(signal: Signal): Boolean {
        val socket = this.socket ?: return false
        return try {
            // تضمين التوكن في الرسائل التي تدعمه
            val signalWithToken = when (signal) {
                is Signal.Register -> signal.copy(token = currentToken)
                is Signal.Offer -> signal.copy() // Offer لا يحتوي على token في الموديل الحالي، يتم إضافته عبر envelope
                is Signal.Answer -> signal.copy()
                is Signal.Ice -> signal.copy()
                is Signal.RpcRequest -> signal.copy()
                is Signal.RpcResponse -> signal.copy()
                else -> signal
            }
            socket.send(json.encodeToString(Signal.serializer(), signalWithToken))
        } catch (_: Throwable) {
            false
        }
    }

    private fun updateState(newState: SignalingState) {
        _state.value = newState
        onState(newState)
    }

    companion object {
        private const val TAG = "SignalingClient"

        fun sanitizeWebSocketUrl(rawUrl: String): String {
            // لا يوجد عنوان احتياطي صلب داخل العميل: العنوان الفارغ يعني «غير مهيأ»
            // ويتولى موزّع نقاط النهاية تزويد القائمة المرشحة وقت التشغيل.
            return com.remotebridge.core.discovery.ServerEndpointResolver.normalize(rawUrl)
        }
    }
}

package com.remotebridge.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.remotebridge.BridgeApplication
import com.remotebridge.controller.ControllerManager
import com.remotebridge.controller.RemoteRepository
import com.remotebridge.core.data.SettingsRepository
import com.remotebridge.core.model.BatteryStatus
import com.remotebridge.core.model.HardwareItemState
import com.remotebridge.core.model.HostInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * نموذج عرض شاشة جهاز التحكم.
 * يدير الاتصال بخادم الإشارات وقائمة الأجهزة المضيفة، مع حالة البطارية والعتاد.
 */
class ControllerViewModel(
    private val settings: SettingsRepository
) : ViewModel() {

    val controllerManager = RepositoryHolder.repository.manager
    val remoteRepository = RepositoryHolder.repository

    val serverUrl: StateFlow<String> = settings.serverUrl
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val deviceName: StateFlow<String> = settings.deviceName
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val state = controllerManager.state

    val hosts = controllerManager.hosts

    /** حالة البطارية المباشرة من المضيف. */
    private val _batteryStatus = MutableStateFlow<BatteryStatus?>(null)
    val batteryStatus: StateFlow<BatteryStatus?> = _batteryStatus.asStateFlow()

    /** حالات العتاد والخدمات النشطة من المضيف. */
    private val _hardwareStates = MutableStateFlow<List<HardwareItemState>>(emptyList())
    val hardwareStates: StateFlow<List<HardwareItemState>> = _hardwareStates.asStateFlow()

    init {
        controllerManager.onBatteryStatus = { level, isCharging, isPlugged, timestampMs ->
            updateBatteryStatus(level, isCharging, isPlugged, timestampMs)
        }
        controllerManager.onHardwareStates = { items ->
            updateHardwareStates(items)
        }
    }

    /**
     * يتصل بخادم الإشارات باستخدام وضع النقل النشط.
     */
    fun connect() {
        viewModelScope.launch {
            val url = serverUrl.value.ifBlank { HostViewModel.DEFAULT_LOCAL_SERVER }
            val name = deviceName.value.ifBlank { "جهاز تحكم" }
            controllerManager.connect(url, name)
        }
    }

    /**
     * يتصل بمضيف محدد.
     */
    fun connectToHost(host: HostInfo) {
        controllerManager.connectToHost(host)
    }

    /**
     * يقطع الاتصال.
     */
    fun disconnect() {
        controllerManager.disconnect()
    }

    /**
     * يطلب حالة البطارية من المضيف عبر RPC.
     */
    fun requestBatteryStatus() {
        viewModelScope.launch {
            controllerManager.sendRequest("battery_status")?.collect { response ->
                if (response.ok) {
                    _batteryStatus.value = BatteryStatus(
                        level = response.data?.get("level")?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                        isCharging = response.data?.get("isCharging")?.jsonPrimitive?.contentOrNull?.let { it == "true" } ?: false,
                        isPlugged = response.data?.get("isPlugged")?.jsonPrimitive?.contentOrNull?.let { it == "true" } ?: false,
                        timestampMs = response.data?.get("timestampMs")?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: System.currentTimeMillis()
                    )
                }
            }
        }
    }

    /**
     * يطلب حالات العتاد من المضيف عبر RPC.
     */
    fun requestHardwareState() {
        viewModelScope.launch {
            controllerManager.sendRequest("hardware_state")?.collect { response ->
                if (response.ok) {
                    val items = response.data?.get("items")?.jsonPrimitive?.contentOrNull
                    // parsed inline in controller via JSON, here we just trigger refresh
                }
            }
        }
    }

    /**
     * يُحدّث حالة البطارية من حدث دفع ورد من المضيف.
     */
    fun updateBatteryStatus(level: Int, isCharging: Boolean, isPlugged: Boolean, timestampMs: Long) {
        _batteryStatus.value = BatteryStatus(level = level, isCharging = isCharging, isPlugged = isPlugged, timestampMs = timestampMs)
    }

    /**
     * يُحدّث حالات العتاد من حدث دفع ورد من المضيف.
     */
    fun updateHardwareStates(items: List<HardwareItemState>) {
        _hardwareStates.value = items
    }

    override fun onCleared() {
        controllerManager.disconnect()
        super.onCleared()
    }

    companion object {
        val Factory: ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val repository = SettingsRepository(BridgeApplication.instance)
                return ControllerViewModel(repository) as T
            }
        }
    }
}
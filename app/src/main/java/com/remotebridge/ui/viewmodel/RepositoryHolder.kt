package com.remotebridge.ui.viewmodel

import com.remotebridge.BridgeApplication
import com.remotebridge.controller.ControllerManager
import com.remotebridge.controller.RemoteRepository
import com.remotebridge.core.data.SettingsRepository

/**
 * حامل بسيط لمشاركة [RemoteRepository] بين الشاشات بطريقة كسولة وآمنة.
 */
object RepositoryHolder {
    val settings: SettingsRepository by lazy {
        SettingsRepository(BridgeApplication.instance)
    }

    val repository: RemoteRepository by lazy {
        RemoteRepository(
            ControllerManager(BridgeApplication.instance)
        )
    }
}
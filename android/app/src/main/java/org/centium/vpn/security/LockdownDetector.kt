package org.centium.vpn.security

import android.os.Build
import org.centium.vpn.vpn.CentiumVpnService

/**
 * Whether Android itself blocks traffic when Centium stops (Always-on VPN with
 * "Block connections without VPN"). Only the running VpnService can ask the system,
 * so the answer is [Status.UNKNOWN] while the VPN is off.
 */
object LockdownDetector {

    enum class Status { UNKNOWN, NOT_ALWAYS_ON, ALWAYS_ON, LOCKDOWN }

    fun status(): Status {
        val service = CentiumVpnService.activeServiceInstance ?: return Status.UNKNOWN
        return when {
            !service.isAlwaysOn -> Status.NOT_ALWAYS_ON
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && service.isLockdownEnabled -> Status.LOCKDOWN
            else -> Status.ALWAYS_ON
        }
    }
}

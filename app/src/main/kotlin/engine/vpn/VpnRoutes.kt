// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.vpn

import android.net.VpnService
import engine.network.NetworkDefaults
import engine.network.PrivateAddressRoutes

internal fun VpnService.Builder.addVpnDefaultRoutes(config: VpnServiceStartConfig) {
    val hasIpv6 = config.enableIpv6 && config.ipv6Address != null
    if (config.bypassPrivateAddresses) {
        // Install the remaining ranges instead of a default route on all supported Android versions.
        PrivateAddressRoutes.ipv4.forEach { addRoute(it.address, it.prefixLength) }
        if (hasIpv6) PrivateAddressRoutes.ipv6.forEach { addRoute(it.address, it.prefixLength) }
    } else {
        addRoute(NetworkDefaults.IPV4_ANY_ADDRESS, 0)
        if (hasIpv6) addRoute(NetworkDefaults.IPV6_ANY_ADDRESS, 0)
    }
}

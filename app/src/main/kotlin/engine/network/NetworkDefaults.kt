// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.network

import app.ProjectInfo

object NetworkDefaults {
    const val IPV4_ANY_ADDRESS = "0.0.0.0"
    const val IPV6_ANY_ADDRESS = "::"
    const val IPV4_LOOPBACK_ADDRESS = "127.0.0.1"
    const val CONNECTIVITY_CHECK_URL = "https://www.gstatic.com/generate_204"
    internal const val PROJECT_HTTP_USER_AGENT = "${ProjectInfo.PROJECT_NAME}/v${ProjectInfo.VERSION_NAME}"
}

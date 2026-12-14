// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.proxy.server.model.Masque
import utils.decodeBase64OrNull
import java.net.URI

internal fun MihomoYamlMap.toMihomoMasqueProxyServer(): Masque {
    val network = string("network")?.lowercase() ?: "h3"
    if (network !in setOf("h2", "h3")) unsupported("Unsupported MASQUE network")
    if (boolean("skip-cert-verify") == true) unsupported("MASQUE requires WARP key verification")
    val uri = URI(string("uri") ?: "https://cloudflareaccess.com")
    if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null ||
        uri.fragment != null || uri.port !in -1..65535 || uri.port == 0
    ) unsupported("Invalid MASQUE URI")
    val privateKey = requiredString("private-key")
    val publicKey = requiredString("public-key")
    if (privateKey.decodeBase64OrNull()?.firstOrNull()?.toInt() != 0x30 ||
        publicKey.decodeBase64OrNull()?.firstOrNull()?.toInt() != 0x30
    ) unsupported("MASQUE requires base64 DER keys")
    return Masque(
        remarks = requiredString("name"),
        server = requiredString("server"),
        port = requiredString("port"),
        sni = string("sni") ?: "consumer-masque.cloudflareclient.com",
        alpn = network,
        host = uri.rawAuthority,
        path = uri.rawPath.ifEmpty { "/" } + uri.rawQuery?.let { "?$it" }.orEmpty(),
        warpPrivateKey = privateKey,
        warpPublicKey = publicKey,
        warpAddress = localCidrAddresses(),
    )
}

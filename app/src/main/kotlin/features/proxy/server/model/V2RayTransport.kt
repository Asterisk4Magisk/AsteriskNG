// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

internal const val V2RayTransportRaw = "raw"
internal const val V2RayTransportMkcp = "mkcp"
internal const val V2RayTransportWebSocket = "websocket"
internal const val V2RayTransportHttpUpgrade = "httpupgrade"
internal const val V2RayTransportXhttp = "xhttp"
internal const val V2RayTransportGrpc = "grpc"
internal const val V2RayTransportXdrive = "xdrive"

internal const val DefaultXdriveService = "google-drive"

private val V2RayTransportOptions = listOf(
    V2RayTransportRaw,
    V2RayTransportMkcp,
    V2RayTransportWebSocket,
    V2RayTransportHttpUpgrade,
    V2RayTransportXhttp,
    V2RayTransportGrpc,
)

private val VlessTransportOptions = V2RayTransportOptions + V2RayTransportXdrive

internal fun transportOptions(allowXdrive: Boolean): List<String> =
    if (allowXdrive) VlessTransportOptions else V2RayTransportOptions

internal val RawHeaderTypes = listOf("none", "http")
internal val XhttpModes = listOf("auto", "packet-up", "stream-up", "stream-one")
internal val GrpcModes = listOf("gun", "multi")
internal val XdriveServices = listOf("", DefaultXdriveService, "s3", "template", "local")

// Restore only transport fields. TLS and REALITY remain shared across the drafts.
internal fun V2RayParameters.selectTransport(next: String, draft: V2RayParameters?) {
    type = next
    path = draft?.path
    host = draft?.host
    headers = draft?.headers
    headerType = draft?.headerType ?: "none"
    httpMethod = draft?.httpMethod
    mtu = draft?.mtu
    tti = draft?.tti
    seed = draft?.seed
    serviceName = draft?.serviceName
    authority = draft?.authority
    mode = draft?.mode
    extra = draft?.extra
    xdriveService = draft?.xdriveService
    xdriveRemoteFolder = draft?.xdriveRemoteFolder
    xdriveSecrets = draft?.xdriveSecrets
    xdriveExtra = draft?.xdriveExtra
    fm = draft?.fm
}

// Keep these names in sync with Xray's transport/internet/tls presets, modern and other fingerprints.
internal val XrayTlsFingerprints = setOf(
    "chrome", "firefox", "safari", "ios", "android", "edge", "360", "qq",
    "random", "randomized", "randomizednoalpn", "unsafe",
    "hellogolang", "hellorandomized", "hellorandomizedalpn", "hellorandomizednoalpn",
    "hellochrome_auto", "hellochrome_155", "hellochrome_133", "hellochrome_131", "hellochrome_120",
    "hellochrome_106_shuffle", "hellochrome_102", "hellochrome_100", "hellochrome_96", "hellochrome_87",
    "hellochrome_83", "hellochrome_72", "hellochrome_70", "hellochrome_62", "hellochrome_58",
    "hellochrome_120_pq", "hellochrome_115_pq_psk", "hellochrome_115_pq",
    "hellochrome_114_padding_psk_shuf", "hellochrome_112_psk_shuf", "hellochrome_100_psk",
    "hellofirefox_auto", "hellofirefox_148", "hellofirefox_120", "hellofirefox_105", "hellofirefox_102",
    "hellofirefox_99", "hellofirefox_65", "hellofirefox_63", "hellofirefox_56", "hellofirefox_55",
    "hellosafari_auto", "hellosafari_26_3", "hellosafari_16_0",
    "helloios_auto", "helloios_14", "helloios_13", "helloios_12_1", "helloios_11_1",
    "helloandroid_11_okhttp", "helloedge_auto", "helloedge_106", "helloedge_85",
    "hello360_auto", "hello360_11_0", "hello360_7_5", "helloqq_auto", "helloqq_11_1",
)

internal fun String?.isValidTlsFingerprint(): Boolean = isNullOrBlank() || lowercase() in XrayTlsFingerprints

internal fun String?.toCanonicalV2RayTransportType(defaultType: String = V2RayTransportRaw): String {
    val normalized = this
        ?.trim()
        ?.lowercase()
        .orEmpty()
        .ifBlank { defaultType }
    return when (normalized) {
        "tcp", V2RayTransportRaw -> V2RayTransportRaw
        "kcp", V2RayTransportMkcp -> V2RayTransportMkcp
        "ws", V2RayTransportWebSocket -> V2RayTransportWebSocket
        "http-upgrade", "http_upgrade", V2RayTransportHttpUpgrade -> V2RayTransportHttpUpgrade
        "splithttp", V2RayTransportXhttp -> V2RayTransportXhttp
        V2RayTransportGrpc -> V2RayTransportGrpc
        else -> normalized
    }
}

internal fun String.toCanonicalKcpHeader(): String =
    if (equals("wechat-video", ignoreCase = true)) "wechat" else this

/** The handshake a client performs with the server before relaying traffic. */
internal enum class ProxyTransportHandshake {
    Tcp,
    Quic,
    WireGuard,

    /** mKCP is connectionless: no exchange happens until traffic is sent. */
    Connectionless,

    /** XDRIVE exchanges data through a storage service. */
    NoSingleEndpoint,
}

// XHTTP pinned to the "h3" ALPN runs over QUIC; mKCP runs over UDP without a handshake.
internal fun v2RayTransportHandshake(type: String?, alpn: List<String>): ProxyTransportHandshake {
    return when (type.toCanonicalV2RayTransportType()) {
        V2RayTransportMkcp -> ProxyTransportHandshake.Connectionless
        V2RayTransportXdrive -> ProxyTransportHandshake.NoSingleEndpoint
        V2RayTransportXhttp -> if (alpn.map { value -> value.trim().lowercase() } == listOf("h3")) {
            ProxyTransportHandshake.Quic
        } else {
            ProxyTransportHandshake.Tcp
        }
        else -> ProxyTransportHandshake.Tcp
    }
}

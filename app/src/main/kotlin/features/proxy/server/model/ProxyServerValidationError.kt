// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

data class ProxyServerValidationIssue(
    val error: ProxyServerValidationError,
    val values: List<String> = emptyList(),
)

enum class ProxyServerValidationError {
    RequiredField,
    ServerAddressContainsInvalidContent,
    InvalidServerAddress,
    NumberRequired,
    PortOutOfRange,
    ValueOutOfRange,
    UnsupportedValue,
    UsernameRequiredForPassword,
    PasswordRequiredForUsername,
    RealityTransportUnsupported,
    RealityShortIdInvalid,
    RealityMldsa65VerifyInvalid,
    WireguardKeyInvalid,
    WireguardRemoteDnsInvalid,
    WireguardReservedCountInvalid,
    WireguardReservedValueInvalid,
    LocalAddressCidrRequired,
    LocalAddressPrefixNumberRequired,
    InvalidLocalAddressCidr,
    MtuNumberRequired,
    MtuOutOfRange,
    InvalidPortHoppingFormat,
    PortHoppingRangeInvalid,
    InvalidBandwidthFormat,
    Sha256Invalid,
    JsonObjectRequired,
    RealityPublicKeyInvalid,
    XrayUserIdInvalid,
    InvalidVlessEncryption,
    VlessPaddingBoundaryInvalid,
    VlessPaddingFormatInvalid,
    VlessPaddingRangeInvalid,
    VlessFirstPaddingInvalid,
    VlessEncryptionVerifierInvalid,
    PathMustStartWithSlash,
    UnsupportedAlpn,
    ChainProxyMemberCountInvalid,
    HysteriaGeckoPacketSizeInvalid,
    HysteriaObfsPasswordTooShort,
    HysteriaObfsUnsupported,
    PortHoppingIntervalNumberRequired,
    PortHoppingIntervalTooSmall,
    Shadowsocks2022KeyBase64Invalid,
    Shadowsocks2022KeyLengthInvalid,
    VlessVisionFlowUnsupported,
    MasqueRemoteDnsInvalid,
    MasqueWarpCredentialsConflict,
    MasqueWarpAddressFamilyDuplicate,
}

internal fun proxyValidationIssue(
    error: ProxyServerValidationError,
    vararg values: Any?,
): ProxyServerValidationIssue {
    return ProxyServerValidationIssue(
        error = error,
        values = values.map { value -> value?.toString().orEmpty() },
    )
}

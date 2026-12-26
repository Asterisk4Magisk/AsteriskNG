// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package app.navigation

import top.yukonga.miuix.kmp.nav.core.NavKey
import data.PersistedProxyServer
import data.decodeProxyServer
import data.toPersistedProxyServer
import features.proxy.server.model.ProxyServer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Required
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.util.UUID

/**
 * Type-safe navigation keys for Miuix navigation.
 * Each destination is a NavKey (data object/data class) and can be saved/restored in the back stack.
 */
@Serializable
sealed interface Route : NavKey {
    @Serializable
    data object Main : Route

    @Serializable
    data object About : Route

    @Serializable
    data object License : Route

    @Serializable
    data object CoreLogs : Route

    @Serializable
    data object AccessLogs : Route

    @Serializable
    data object LogcatLogs : Route

    @Serializable
    data object ResourceManagement : Route

    @Serializable
    data object SubscriptionGroupList : Route

    @Serializable
    data class ProxyServerEditor(
        @Serializable(with = ProxyServerRouteSerializer::class)
        val ps: ProxyServer<*>,
        val serverId: Int,
        val groupId: Int? = null,
        val returnGroupId: Int? = null,
        // Keep the original serialized back-stack format across app updates.
        @Required private val resultKey: String = "proxy-server-edit-result",
        // Keep saved entry state independent of the mutable proxy configuration.
        val entryId: String = UUID.randomUUID().toString(),
    ) : Route
}

data class ProxyServerEditResult(
    val serverId: Int,
    val server: ProxyServer<*>,
    val groupId: Int? = null,
    val returnGroupId: Int? = null,
)

internal object ProxyServerRouteSerializer : KSerializer<ProxyServer<*>> {
    private val delegate = PersistedProxyServer.serializer()

    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: ProxyServer<*>) {
        encoder.encodeSerializableValue(delegate, value.toPersistedProxyServer())
    }

    override fun deserialize(decoder: Decoder): ProxyServer<*> {
        return decoder.decodeSerializableValue(delegate).decodeProxyServer()
    }
}

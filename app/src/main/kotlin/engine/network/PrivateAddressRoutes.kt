// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.network

import java.math.BigInteger
import java.net.Inet6Address
import java.net.InetAddress

internal object PrivateAddressRoutes {
    private val Ipv4MappedPrefix = BigInteger("ffff00000000", 16)

    private val ipv4Exclusions = listOf(
        "0.0.0.0/8",
        "10.0.0.0/8",
        "100.64.0.0/10",
        "127.0.0.0/8",
        "169.254.0.0/16",
        "172.16.0.0/12",
        "192.168.0.0/16",
        "224.0.0.0/4",
        "240.0.0.0/4",
    ).map { checkNotNull(parseCidrAddressOrNull(it)).toAddressRange() }

    private val ipv6Exclusions = listOf(
        "::/128",
        "::1/128",
        "::ffff:0:0/96",
        "fc00::/7",
        "fe80::/10",
        "ff00::/8",
    ).map { checkNotNull(parseCidrAddressOrNull(it)).toAddressRange() }

    val ipv4: List<NetworkCidrAddress> by lazy {
        excludeFrom(NetworkCidrAddress(NetworkDefaults.IPV4_ANY_ADDRESS, 0))
    }

    val ipv6: List<NetworkCidrAddress> by lazy {
        excludeFrom(NetworkCidrAddress(NetworkDefaults.IPV6_ANY_ADDRESS, 0))
    }

    /** Returns the part of an existing route that should still enter the VPN. */
    fun excludeFrom(route: NetworkCidrAddress): List<NetworkCidrAddress> {
        val isIpv6 = ':' in route.address
        val range = route.toAddressRange()
        val exclusions = if (isIpv6) ipv6Exclusions else ipv4Exclusions
        val remaining = exclusions.fold(listOf(range)) { ranges, excluded ->
            ranges.flatMap { it.subtract(excluded) }
        }
        return buildList {
            remaining.forEach { addCidrs(it, isIpv6) }
        }
    }

    private fun NetworkCidrAddress.toAddressRange(): AddressRange {
        val isIpv6 = ':' in address
        val bytes = InetAddress.getByName(address).address
        val value = BigInteger(1, bytes)
        // InetAddress returns four bytes for IPv4-mapped IPv6 literals.
        val addressValue = if (isIpv6 && bytes.size == 4) value.or(Ipv4MappedPrefix) else value
        val hostBits = (if (isIpv6) 128 else 32) - prefixLength
        val start = addressValue.shiftRight(hostBits).shiftLeft(hostBits)
        return AddressRange(start, start + BigInteger.ONE.shiftLeft(hostBits) - BigInteger.ONE)
    }

    private fun MutableList<NetworkCidrAddress>.addCidrs(range: AddressRange, isIpv6: Boolean) {
        val addressBits = if (isIpv6) 128 else 32
        var start = range.start
        while (start <= range.end) {
            val availableBits = (range.end - start + BigInteger.ONE).bitLength() - 1
            val alignmentBits = if (start.signum() == 0) addressBits else start.lowestSetBit
            val hostBits = minOf(alignmentBits, availableBits)
            add(NetworkCidrAddress(start.toAddress(isIpv6), addressBits - hostBits))
            start += BigInteger.ONE.shiftLeft(hostBits)
        }
    }

    private fun BigInteger.toAddress(isIpv6: Boolean): String {
        val bytes = ByteArray(if (isIpv6) 16 else 4)
        val encoded = toByteArray()
        val length = minOf(bytes.size, encoded.size)
        encoded.copyInto(bytes, bytes.size - length, encoded.size - length)
        return if (isIpv6) {
            Inet6Address.getByAddress(null, bytes, -1).hostAddress
        } else {
            InetAddress.getByAddress(bytes).hostAddress
        }
    }

    private data class AddressRange(val start: BigInteger, val end: BigInteger) {
        fun subtract(excluded: AddressRange): List<AddressRange> {
            if (end < excluded.start || start > excluded.end) return listOf(this)
            return buildList {
                if (start < excluded.start) add(AddressRange(start, excluded.start - BigInteger.ONE))
                if (end > excluded.end) add(AddressRange(excluded.end + BigInteger.ONE, end))
            }
        }
    }
}

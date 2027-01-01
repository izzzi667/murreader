package com.reader.app.ui

import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InterfaceAddress
import java.net.NetworkInterface

/**
 * Выбирает локальный адрес, который Chromecast сможет открыть по HTTP.
 *
 * Cast-соединение может идти через Wi-Fi, пока обычный UDP-сокет уходит в VPN
 * или мобильную сеть. Поэтому сначала ищем адрес в той же подсети, что и
 * приёмник, и только потом спрашиваем маршрут у UDP-сокета. IPv4 предпочитаем:
 * его проще открыть приёмнику, и по нему обычно не бывает проблем со scope-id
 * у link-local IPv6.
 */
internal fun castLocalAddress(receiver: InetAddress?): InetAddress? {
    if (receiver != null) {
        sameSubnetAddress(receiver)?.let { return it }
        udpLocalAddress(receiver)?.let { return it }
    }
    return fallbackLanAddress()
}

private fun sameSubnetAddress(receiver: InetAddress): InetAddress? {
    val target = receiver.address
    var best: InetAddress? = null
    var bestScore = Int.MAX_VALUE
    for (network in networkInterfaces()) {
        if (!network.isUp || network.isLoopback) continue
        for (candidate in interfaceAddresses(network)) {
            val address = candidate.address ?: continue
            if (address.isLoopbackAddress) continue
            if (address.address.size != target.size) continue
            val prefix = candidate.networkPrefixLength.toInt()
            if (prefix <= 0 || !sameSubnet(address.address, target, prefix)) continue
            val score = addressScore(address)
            if (score < bestScore) {
                best = address
                bestScore = score
            }
        }
    }
    return best
}

private fun udpLocalAddress(receiver: InetAddress): InetAddress? = runCatching {
    DatagramSocket().use { socket ->
        socket.connect(receiver, 8009)
        socket.localAddress
    }
}.getOrNull()?.takeIf { !it.isAnyLocalAddress }

private fun fallbackLanAddress(): InetAddress? {
    var best: InetAddress? = null
    var bestScore = Int.MAX_VALUE
    for (network in networkInterfaces()) {
        if (!network.isUp || network.isLoopback) continue
        for (candidate in interfaceAddresses(network)) {
            val address = candidate.address ?: continue
            if (address.isLoopbackAddress) continue
            val score = addressScore(address)
            if (score < bestScore) {
                best = address
                bestScore = score
            }
        }
    }
    return best
}

private fun addressScore(address: InetAddress): Int = when {
    address is Inet4Address && address.isSiteLocalAddress -> 0
    address is Inet4Address && !address.isLinkLocalAddress -> 1
    address !is Inet4Address && !address.isLinkLocalAddress -> 2
    address is Inet4Address -> 3
    else -> 4
}

private fun sameSubnet(local: ByteArray, remote: ByteArray, prefixLength: Int): Boolean {
    val fullBytes = prefixLength / 8
    val remainingBits = prefixLength % 8
    for (index in 0 until fullBytes) {
        if (index >= local.size || index >= remote.size) return false
        if (local[index] != remote[index]) return false
    }
    if (remainingBits > 0 && fullBytes < local.size && fullBytes < remote.size) {
        val mask = (0xFF shl (8 - remainingBits)) and 0xFF
        if ((local[fullBytes].toInt() and mask) != (remote[fullBytes].toInt() and mask)) return false
    }
    return true
}

private fun networkInterfaces(): List<NetworkInterface> =
    runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }
        .getOrDefault(emptyList())

private fun interfaceAddresses(network: NetworkInterface): List<InterfaceAddress> =
    runCatching { network.interfaceAddresses.orEmpty() }.getOrDefault(emptyList())

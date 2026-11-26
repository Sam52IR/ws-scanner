package com.wsscanner.app.model

enum class ProtocolType(val label: String, val defaultPorts: List<Int>) {
    STEALTH("Stealth (TLS)", listOf(443, 8443, 80, 587)),
    WSTUNNEL("WStunnel", listOf(443)),
    OPENVPN_TCP("OpenVPN TCP", listOf(443, 80, 1194, 587)),
    IKEV2("IKEv2 (UDP 500)", listOf(500))
}

data class ServerNode(
    val country: String,
    val countryCode: String,
    val city: String,
    val nick: String,
    val proOnly: Boolean,
    val hostname: String,
    val ip: String,
    val ip2: String,
    val ip3: String
) {
    fun ipFor(protocol: ProtocolType): String = when (protocol) {
        ProtocolType.STEALTH, ProtocolType.WSTUNNEL -> ip3.ifBlank { ip2.ifBlank { ip } }
        ProtocolType.OPENVPN_TCP -> ip2.ifBlank { ip }
        ProtocolType.IKEV2 -> ip.ifBlank { ip2 }
    }
}

data class CaptchaChallenge(
    val secureToken: String,
    val backgroundBase64: String?,
    val sliderBase64: String?,
    val topY: Int
)

data class SessionInfo(
    val isPremium: Boolean,
    val locHash: String,
    val sessionAuthHash: String
)

data class ProbeResult(
    val node: ServerNode,
    val protocol: ProtocolType,
    val port: Int,
    val targetIp: String,
    val success: Boolean,
    val latencyMs: Long,
    val detail: String
)

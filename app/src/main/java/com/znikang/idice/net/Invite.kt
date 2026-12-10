package com.znikang.idice.net

import android.net.Uri
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * What a room QR code carries: idice://join?h=IP&p=PORT&c=CODE&n=HOST[&s=SSID&k=PASS&t=wpa2|sae]
 * The optional Wi-Fi part is present when the host opened a phone hotspot, so scanning
 * both joins that Wi-Fi and enters the room. Same format on iOS.
 */
data class Invite(
    val host: String, val port: Int, val code: String, val hostName: String,
    val ssid: String? = null, val pass: String? = null, val security: String? = null,
) {
    fun toUri(): String = Uri.Builder().scheme("idice").authority("join")
        .appendQueryParameter("h", host).appendQueryParameter("p", port.toString())
        .appendQueryParameter("c", code).appendQueryParameter("n", hostName)
        .apply {
            if (!ssid.isNullOrEmpty()) {
                appendQueryParameter("s", ssid); appendQueryParameter("k", pass ?: "")
                appendQueryParameter("t", security ?: "wpa2")
            }
        }.build().toString()

    companion object {
        fun parse(text: String?): Invite? = runCatching {
            val u = Uri.parse(text?.trim() ?: return null)
            if (u.scheme != "idice" || u.host != "join") return null
            val h = u.getQueryParameter("h") ?: return null
            val p = u.getQueryParameter("p")?.toIntOrNull() ?: return null
            Invite(h, p, u.getQueryParameter("c") ?: "", u.getQueryParameter("n") ?: "房主",
                u.getQueryParameter("s")?.ifEmpty { null }, u.getQueryParameter("k"), u.getQueryParameter("t"))
        }.getOrNull()
    }
}

/**
 * This phone's LAN IPv4. With [hotspot] it prefers the soft-AP interface (ap0 / swlan0 / wlan1 …),
 * otherwise the Wi-Fi station (wlan0). Cellular / VPN interfaces are ignored.
 */
fun localIpv4(hotspot: Boolean = false): String? {
    val skip = listOf("rmnet", "ccmni", "v4-", "tun", "dummy", "ppp", "pdp", "clat", "ims")
    val apNames = listOf("ap", "swlan", "softap", "wlan1", "wifi-ap", "wigig")
    val addrs = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && skip.none { s -> it.name.startsWith(s) } }
            .flatMap { ni ->
                ni.inetAddresses.toList().filterIsInstance<Inet4Address>()
                    .filter { it.isSiteLocalAddress }.map { ni.name to (it.hostAddress ?: "") }
            }
    }.getOrDefault(emptyList())
    val pick = if (hotspot)
        addrs.firstOrNull { (n, _) -> apNames.any { n.startsWith(it) } } ?: addrs.firstOrNull { it.first != "wlan0" }
    else addrs.firstOrNull { it.first == "wlan0" } ?: addrs.firstOrNull { it.first.startsWith("wlan") }
    return (pick ?: addrs.firstOrNull())?.second?.ifEmpty { null }
}

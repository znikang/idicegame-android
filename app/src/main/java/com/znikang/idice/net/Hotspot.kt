package com.znikang.idice.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.SoftApConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Handler
import android.os.Looper

/** Host side: a phone hotspot (no internet) just for the game, via LocalOnlyHotspot. */
class Hotspot(context: Context) {
    private val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null

    /** [onReady] gets ssid, passphrase and security ("wpa2" or "sae"). */
    fun start(onReady: (String, String, String) -> Unit, onFail: (String) -> Unit) {
        if (reservation != null) return
        try {
            wm.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(r: WifiManager.LocalOnlyHotspotReservation) {
                    reservation = r
                    if (Build.VERSION.SDK_INT >= 30) {
                        val c = r.softApConfiguration
                        val ssid = if (Build.VERSION.SDK_INT >= 33) c.wifiSsid?.toString()?.trim('"')
                        else @Suppress("DEPRECATION") c.ssid
                        val sae = c.securityType == SoftApConfiguration.SECURITY_TYPE_WPA3_SAE
                        onReady(ssid ?: "", c.passphrase ?: "", if (sae) "sae" else "wpa2")
                    } else {
                        @Suppress("DEPRECATION") val c = r.wifiConfiguration
                        @Suppress("DEPRECATION")
                        onReady(c?.SSID?.trim('"') ?: "", c?.preSharedKey?.trim('"') ?: "", "wpa2")
                    }
                }
                override fun onFailed(reason: Int) {
                    onFail(when (reason) {
                        ERROR_INCOMPATIBLE_MODE -> "請先關掉手機的「個人熱點/網路共用」再試一次"
                        ERROR_TETHERING_DISALLOWED -> "這支手機不允許開熱點"
                        ERROR_NO_CHANNEL -> "找不到可用的 Wi-Fi 頻道,請稍後再試"
                        else -> "開熱點失敗(代碼 $reason)"
                    })
                }
                override fun onStopped() { reservation = null }
            }, Handler(Looper.getMainLooper()))
        } catch (e: SecurityException) {
            onFail("需要權限才能開熱點" + if (Build.VERSION.SDK_INT < 33) ",並請打開手機的「定位」" else "")
        } catch (e: IllegalStateException) {
            onFail("熱點已經在開啟中")
        }
    }

    val active get() = reservation != null

    fun stop() { runCatching { reservation?.close() }; reservation = null }
}

/** Client side: join the host's hotspot for this app only (Android 10+), then hand back that network. */
class WifiJoiner(context: Context) {
    private val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun join(ssid: String, pass: String, security: String?, onNetwork: (Network) -> Unit, onFail: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 29) { onFail("這支手機版本較舊,請先到設定手動連上「$ssid」,再掃一次"); return }
        val spec = WifiNetworkSpecifier.Builder().setSsid(ssid).apply {
            if (security == "sae") setWpa3Passphrase(pass) else setWpa2Passphrase(pass)
        }.build()
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(spec).build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { onNetwork(network) }
            override fun onUnavailable() { onFail("沒有連上「$ssid」(可能按了取消或距離太遠)") }
        }
        callback = cb
        runCatching { cm.requestNetwork(req, cb, 60_000) }.onFailure { onFail("無法連線 Wi-Fi:${it.message}") }
    }

    /** Releasing the request also drops the app-only Wi-Fi connection. */
    fun stop() { callback?.let { runCatching { cm.unregisterNetworkCallback(it) } }; callback = null }
}

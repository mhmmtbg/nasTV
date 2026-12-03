package com.mhmmtbg.nastv.smb

import android.content.Context
import android.net.ConnectivityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

data class NasDevice(val ip: String, val name: String?) {
    val title: String get() = name ?: ip
}

/** Yerel ağdaki SMB (445) portu açık cihazları bulur. */
object NetDiscovery {

    private fun localIpv4(context: Context): Pair<Inet4Address, Int>? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val lp = runCatching { cm.getLinkProperties(cm.activeNetwork) }.getOrNull()
        lp?.linkAddresses?.forEach { la ->
            val a = la.address
            if (a is Inet4Address && !a.isLoopbackAddress && !a.isLinkLocalAddress) return a to la.prefixLength
        }
        // Yedek: arayüzleri gez
        runCatching {
            for (ni in NetworkInterface.getNetworkInterfaces()) {
                if (!ni.isUp || ni.isLoopback) continue
                for (ia in ni.interfaceAddresses) {
                    val a = ia.address
                    if (a is Inet4Address && a.isSiteLocalAddress) return a to ia.networkPrefixLength.toInt()
                }
            }
        }
        return null
    }

    private fun toInt(a: Inet4Address): Int {
        val b = a.address
        return (b[0].toInt() and 0xff shl 24) or (b[1].toInt() and 0xff shl 16) or
            (b[2].toInt() and 0xff shl 8) or (b[3].toInt() and 0xff)
    }

    private fun toIp(i: Int) = "${i ushr 24 and 0xff}.${i ushr 16 and 0xff}.${i ushr 8 and 0xff}.${i and 0xff}"

    private fun portOpen(ip: String, port: Int, timeout: Int): Boolean = try {
        Socket().use { s ->
            s.connect(InetSocketAddress(ip, port), timeout)
            true
        }
    } catch (e: Exception) {
        false
    }

    private fun reverseName(ip: String): String? = runCatching {
        val n = InetAddress.getByName(ip).canonicalHostName
        if (n == ip) null else n.substringBefore('.').takeIf { it.isNotBlank() }
    }.getOrNull()

    fun scan(context: Context, smb: SmbManager): Flow<NasDevice> = channelFlow {
        val (self, prefixRaw) = localIpv4(context) ?: throw IOException("Wi-Fi ağına bağlı görünmüyorsun")
        val prefix = prefixRaw.coerceIn(24, 30)
        val me = toInt(self)
        val mask = if (prefix == 0) 0 else (-1 shl (32 - prefix))
        val net = me and mask
        val count = (1 shl (32 - prefix)) - 2
        val sem = Semaphore(48)
        val jobs = (1..count).map { off ->
            val ipInt = net + off
            launch {
                if (ipInt == me) return@launch
                val ip = toIp(ipInt)
                val open = sem.withPermit { portOpen(ip, 445, 600) || portOpen(ip, 139, 400) }
                if (open) {
                    val name = smb.netbiosName(ip) ?: reverseName(ip)
                    send(NasDevice(ip, name))
                }
            }
        }
        jobs.forEach { it.join() }
    }.flowOn(Dispatchers.IO)
}

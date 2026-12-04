package id.oktav.sinyalradar.scan

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

/**
 * Mencari perangkat di jaringan Wi-Fi yang sama (kamera IP, TV, printer, ponsel)
 * dengan mencoba menyambung ke port-port umum. Hanya untuk jaringan Anda sendiri.
 */
object LanScanner {

    data class Host(
        val ip: String,
        val hostname: String?,
        val openPorts: List<Int>,
        val isGateway: Boolean,
        val netbiosName: String? = null,
    )

    // Diurutkan dari yang paling umum agar cepat.
    private val PORTS = listOf(80, 443, 554, 8080, 62078, 8008, 9100, 445, 22, 5555, 8000, 37777, 34567, 8899, 8009, 1883)

    suspend fun scan(
        context: Context,
        onProgress: (Int) -> Unit,
        onHost: (Host) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
            ?: return@withContext "Layanan jaringan tidak tersedia."
        val net = cm.activeNetwork
            ?: return@withContext "Tidak terhubung ke jaringan. Sambungkan ke Wi-Fi untuk memindai jaringan lokal."
        val caps = cm.getNetworkCapabilities(net)
        val isLocal = caps != null && (
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            )
        if (!isLocal) {
            return@withContext "Sambungkan ke Wi-Fi untuk memindai perangkat di jaringan lokal."
        }
        val lp = cm.getLinkProperties(net)
            ?: return@withContext "Info jaringan tidak tersedia."
        val linkAddr = lp.linkAddresses.firstOrNull { it.address is Inet4Address }
            ?: return@withContext "Alamat IP lokal tidak ditemukan."
        val gateway = lp.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress

        val b = linkAddr.address.address
        val prefix = "${b[0].toInt() and 0xFF}.${b[1].toInt() and 0xFF}.${b[2].toInt() and 0xFF}"
        val self = b[3].toInt() and 0xFF

        val done = AtomicInteger(0)
        val found = AtomicInteger(0)
        val limit = Semaphore(48)

        coroutineScope {
            for (i in 1..254) {
                launch {
                    if (i != self) {
                        limit.withPermit {
                            val ip = "$prefix.$i"
                            val host = probe(ip, ip == gateway)
                            if (host != null) {
                                found.incrementAndGet()
                                onHost(host)
                            }
                        }
                    }
                    onProgress(done.incrementAndGet() * 100 / 254)
                }
            }
        }
        "Jaringan $prefix.0/24: ${found.get()} perangkat lain ditemukan."
    }

    private fun probe(ip: String, isGateway: Boolean): Host? {
        val open = mutableListOf<Int>()
        var alive = false
        for (port in PORTS) {
            when (tryConnect(ip, port)) {
                Probe.OPEN -> {
                    open += port
                    alive = true
                }
                Probe.REFUSED -> alive = true
                Probe.NONE -> {}
            }
        }
        if (!alive) {
            alive = try {
                InetAddress.getByName(ip).isReachable(300)
            } catch (_: Exception) {
                false
            }
        }
        if (!alive && !isGateway) return null
        val hostname = try {
            InetAddress.getByName(ip).canonicalHostName.takeIf { it != ip }
        } catch (_: Exception) {
            null
        }
        val netbios = NetBios.query(ip)
        return Host(ip, hostname, open, isGateway, netbios)
    }

    private enum class Probe { OPEN, REFUSED, NONE }

    private fun tryConnect(ip: String, port: Int): Probe = try {
        Socket().use { it.connect(InetSocketAddress(ip, port), 200) }
        Probe.OPEN
    } catch (e: ConnectException) {
        // "Connection refused" berarti perangkatnya ada, hanya port-nya tertutup.
        if (e.message?.contains("ECONNREFUSED") == true || e.message?.contains("refused") == true) {
            Probe.REFUSED
        } else {
            Probe.NONE
        }
    } catch (_: Exception) {
        Probe.NONE
    }
}

package id.oktav.sinyalradar.scan

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/** Nama perangkat di jaringan lokal yang ditemukan lewat mDNS, NetBIOS, atau UPnP. */
data class NetName(
    val ip: String,
    val name: String,
    val source: String,
    val categoryHint: String? = null,
    val model: String? = null,
)

/** Mengubah escape DNS seperti "Budi\032iPhone" menjadi "Budi iPhone". */
private fun decodeDns(s: String): String =
    Regex("\\\\(\\d{3})").replace(s) { m -> m.groupValues[1].toInt().toChar().toString() }
        .replace("\\.", ".")
        .trim()

/**
 * mDNS / Bonjour: banyak perangkat mengumumkan namanya sendiri di Wi-Fi,
 * misalnya "iPhone Budi", "MacBook Andi", "TV Ruang Tamu".
 */
class MdnsDiscovery(
    context: Context,
    private val scope: CoroutineScope,
    private val onName: (NetName) -> Unit,
) {
    private val nsd: NsdManager? = context.getSystemService(NsdManager::class.java)
    private val listeners = mutableListOf<NsdManager.DiscoveryListener>()
    private val queue = Channel<NsdServiceInfo>(Channel.UNLIMITED)
    private var worker: Job? = null
    private val seen = ConcurrentHashMap.newKeySet<String>()

    companion object {
        /** Jenis layanan → tebakan kategori (null = pakai kategori yang sudah ada). */
        private val TYPES: Map<String, String?> = linkedMapOf(
            "_companion-link._tcp" to "Perangkat Apple (iPhone/iPad/Mac)",
            "_airplay._tcp" to "Apple TV / AirPlay",
            "_raop._tcp" to "Audio (speaker AirPlay)",
            "_googlecast._tcp" to "Chromecast / Smart TV",
            "_androidtvremote2._tcp" to "Android TV",
            "_spotify-connect._tcp" to "Audio (speaker Spotify)",
            "_ipp._tcp" to "Printer",
            "_printer._tcp" to "Printer",
            "_smb._tcp" to "Komputer (berbagi file)",
            "_workstation._tcp" to "Komputer / laptop",
            "_device-info._tcp" to null,
            "_hap._tcp" to "Perangkat IoT (HomeKit)",
            "_adb-tls-connect._tcp" to "Ponsel Android",
            "_http._tcp" to null,
        )
    }

    fun start() {
        val m = nsd ?: return
        if (listeners.isNotEmpty()) return
        seen.clear()
        worker = scope.launch(Dispatchers.IO) {
            for (info in queue) resolve(m, info)
        }
        for (type in TYPES.keys) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    val id = "${serviceInfo.serviceType}|${serviceInfo.serviceName}"
                    if (seen.add(id)) queue.trySend(serviceInfo)
                }
            }
            try {
                m.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
                listeners += listener
            } catch (_: Exception) {
            }
        }
    }

    fun stop() {
        val m = nsd ?: return
        for (l in listeners) {
            try {
                m.stopServiceDiscovery(l)
            } catch (_: Exception) {
            }
        }
        listeners.clear()
        worker?.cancel()
        worker = null
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(m: NsdManager, info: NsdServiceInfo) {
        val resolved = withTimeoutOrNull(4000L) {
            suspendCancellableCoroutine<NsdServiceInfo?> { cont ->
                try {
                    m.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }

                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            if (cont.isActive) cont.resume(serviceInfo)
                        }
                    })
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        } ?: return

        val host = resolved.host ?: return
        if (host !is Inet4Address) return
        val ip = host.hostAddress ?: return
        val rawType = info.serviceType ?: ""
        val type = TYPES.keys.firstOrNull { rawType.contains(it) } ?: return

        val attrs: Map<String, ByteArray> = try {
            resolved.attributes ?: emptyMap()
        } catch (_: Exception) {
            emptyMap()
        }
        fun attr(k: String): String? = attrs[k]?.let { String(it, Charsets.UTF_8) }?.takeIf { it.isNotBlank() }

        var name = decodeDns(resolved.serviceName ?: info.serviceName ?: return)
        if (type == "_raop._tcp" && name.contains('@')) name = name.substringAfter('@')
        if (type == "_googlecast._tcp") name = attr("fn") ?: name
        if (name.isBlank()) return
        val model = attr("md") ?: attr("model") ?: attr("am")
        onName(NetName(ip, name, "mDNS", TYPES[type], model))
    }
}

/** NetBIOS: nama komputer Windows (mis. "DESKTOP-BUDI") lewat kueri status port 137. */
object NetBios {
    private val QUERY: ByteArray = ByteArrayOutputStream().apply {
        write(byteArrayOf(0x52, 0x41, 0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        write(0x20)
        write("CK".toByteArray(Charsets.US_ASCII))
        repeat(30) { write('A'.code) }
        write(0x00)
        write(byteArrayOf(0x00, 0x21, 0x00, 0x01))
    }.toByteArray()

    fun query(ip: String, timeoutMs: Int = 400): String? = try {
        DatagramSocket().use { s ->
            s.soTimeout = timeoutMs
            s.send(DatagramPacket(QUERY, QUERY.size, InetAddress.getByName(ip), 137))
            val buf = ByteArray(1024)
            val p = DatagramPacket(buf, buf.size)
            s.receive(p)
            parse(buf, p.length)
        }
    } catch (_: Exception) {
        null
    }

    private fun parse(b: ByteArray, len: Int): String? {
        if (len < 57) return null
        val count = b[56].toInt() and 0xFF
        var off = 57
        for (i in 0 until count) {
            if (off + 18 > len) return null
            val name = String(b, off, 15, Charsets.US_ASCII).trim()
            val suffix = b[off + 15].toInt() and 0xFF
            val isGroup = (b[off + 16].toInt() and 0x80) != 0
            if (suffix == 0x00 && !isGroup && name.isNotBlank()) return name
            off += 18
        }
        return null
    }
}

/** UPnP/SSDP: TV, router, NAS, dan pemutar media mengumumkan "friendlyName" mereka. */
object Ssdp {
    private const val MSEARCH =
        "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: ssdp:all\r\n\r\n"

    suspend fun discover(context: Context, onName: (NetName) -> Unit) = withContext(Dispatchers.IO) {
        val wm = context.applicationContext.getSystemService(WifiManager::class.java)
        val lock = try {
            wm?.createMulticastLock("sinyalradar-ssdp")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
            null
        }
        val locations = LinkedHashMap<String, String>()
        try {
            DatagramSocket().use { s ->
                s.soTimeout = 600
                val group = InetAddress.getByName("239.255.255.250")
                val data = MSEARCH.toByteArray(Charsets.US_ASCII)
                repeat(2) { s.send(DatagramPacket(data, data.size, group, 1900)) }
                val end = System.currentTimeMillis() + 3500
                val buf = ByteArray(4096)
                val locRegex = Regex("(?im)^location:\\s*(\\S+)")
                while (System.currentTimeMillis() < end && isActive) {
                    try {
                        val p = DatagramPacket(buf, buf.size)
                        s.receive(p)
                        val text = String(p.data, 0, p.length, Charsets.UTF_8)
                        val loc = locRegex.find(text)?.groupValues?.get(1)
                        val ip = p.address?.hostAddress
                        if (loc != null && ip != null && !locations.containsKey(ip)) locations[ip] = loc
                    } catch (_: SocketTimeoutException) {
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                lock?.release()
            } catch (_: Exception) {
            }
        }

        for ((ip, loc) in locations) {
            if (!isActive) break
            val xml = fetch(loc, ip) ?: continue
            val friendly = tag(xml, "friendlyName") ?: continue
            val model = listOfNotNull(tag(xml, "manufacturer"), tag(xml, "modelName"))
                .joinToString(" ").ifBlank { null }
            val type = tag(xml, "deviceType")?.lowercase().orEmpty()
            val hint = when {
                "mediarenderer" in type || "tv" in type -> "Smart TV / pemutar media"
                "internetgatewaydevice" in type -> "Router (gerbang jaringan)"
                "printer" in type -> "Printer"
                "mediaserver" in type -> "Server media / NAS"
                else -> null
            }
            onName(NetName(ip, friendly, "UPnP", hint, model))
        }
    }

    /** Hanya mengambil deskripsi dari alamat yang sama dengan perangkat yang menjawab. */
    private fun fetch(url: String, expectedIp: String): String? = try {
        val u = URL(url)
        if (u.protocol != "http" || u.host != expectedIp) {
            null
        } else {
            val c = u.openConnection() as HttpURLConnection
            c.connectTimeout = 1500
            c.readTimeout = 1500
            try {
                c.inputStream.bufferedReader().use { it.readText() }.take(200_000)
            } finally {
                c.disconnect()
            }
        }
    } catch (_: Exception) {
        null
    }

    private fun tag(xml: String, name: String): String? =
        Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)
            ?.replace("&amp;", "&")?.replace("&lt;", "<")?.replace("&gt;", ">")
            ?.replace("&quot;", "\"")?.replace("&apos;", "'")
            ?.trim()?.takeIf { it.isNotBlank() }
}

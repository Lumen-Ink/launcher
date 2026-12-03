package app.lumen.launcher.localsend

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import app.lumen.launcher.net.Http
import app.lumen.launcher.system.DebugLog
import java.io.IOException
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.Proxy
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import okio.source
import org.json.JSONObject

/** Ein LocalSend-Gerät im selben Netz. */
@Immutable
data class LocalSendDevice(
    val ip: String,
    val port: Int,
    val https: Boolean,
    val alias: String,
    val deviceModel: String?,
    val deviceType: String?,
    /** HTTPS: SHA-256 des Zertifikats – damit wird beim Senden geprüft, dass es wirklich dieses Gerät ist. */
    val fingerprint: String?,
)

/** Was gesendet wird: eine Datei (Uri) oder ein Text (erscheint beim Empfänger als Nachricht). */
sealed interface SendItem {
    val id: String
    val name: String
    val size: Long
    val mime: String

    class File(override val id: String, val uri: Uri, override val name: String, override val size: Long, override val mime: String) : SendItem
    class Text(override val id: String, val text: String) : SendItem {
        private val bytes = text.toByteArray()
        override val name = "$id.txt"
        override val size = bytes.size.toLong()
        override val mime = "text/plain"
        fun bytes() = bytes
    }
}

sealed interface SendResult {
    data object Done : SendResult
    data object PinRequired : SendResult
    data object Rejected : SendResult
    data object Busy : SendResult
    data object Cancelled : SendResult
    class Failed(val message: String) : SendResult
}

/** Das lokale Netz, über das alles läuft. [network] ist null, wenn das Handy selbst der Hotspot ist. */
class LanNetwork(val network: Network?, val iface: NetworkInterface?, val ip: InetAddress) {
    override fun equals(other: Any?) = other is LanNetwork && other.network == network && other.ip == ip
    override fun hashCode() = 31 * (network?.hashCode() ?: 0) + ip.hashCode()
}

/** Laufender Sendevorgang – lässt sich jederzeit sofort abbrechen, auch mitten in einer Datei. */
class SendHandle {
    @Volatile var cancelled = false
        private set
    @Volatile internal var call: Call? = null
    @Volatile internal var ip: String? = null
    @Volatile internal var sessionId: String? = null

    fun cancel() {
        cancelled = true
        call?.cancel()
    }

    internal fun execute(call: Call): Response {
        this.call = call
        if (cancelled) call.cancel()
        return call.execute()
    }
}

/**
 * LocalSend-Protokoll v2 (github.com/localsend/protocol), geprüft gegen LocalSend 1.19:
 *  • Jede HTTPS-Verbindung braucht ein eigenes Client-Zertifikat, und der gemeldete
 *    Fingerabdruck muss dazu passen ([LsIdentity]) – sonst wird sie abgewiesen.
 *  • Entdecken: Ankündigung per Multicast; andere antworten per POST /register an [LsServer].
 *    Zusätzlich werden Ankündigungen anderer beantwortet und das /24-Netz direkt abgefragt.
 *  • Senden: POST /prepare-upload (Empfänger bestätigt) → POST /upload je Datei.
 */
object LocalSend {
    const val PORT = 53317
    internal const val API = "/api/localsend/v2"
    private const val GROUP = "224.0.0.167"
    private const val RESCAN_MS = 30_000L

    val alias: String get() = "Lumen · ${Build.MODEL}"

    /** Unsere Geräteinfos, wie sie /info und /register liefern. */
    internal fun info(identity: LsIdentity, port: Int): JSONObject = JSONObject()
        .put("alias", alias)
        .put("version", "2.1")
        .put("deviceModel", Build.MANUFACTURER.replaceFirstChar { it.uppercase() })
        .put("deviceType", "mobile")
        .put("fingerprint", identity.fingerprint)
        .put("port", port)
        .put("protocol", "https")
        .put("download", false)

    private fun client(identity: LsIdentity, lan: LanNetwork?, trust: PinningTrustManager, connectMs: Long, readMs: Long): OkHttpClient =
        Http.client.newBuilder()
            .apply { lan?.network?.let { socketFactory(it.socketFactory) } } // nie über Mobilfunk oder VPN
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .protocols(listOf(Protocol.HTTP_1_1))
            .retryOnConnectionFailure(false) // eine wiederholte Anfrage würde als "belegt" abgewiesen
            .sslSocketFactory(identity.sslContext(trust).socketFactory, trust)
            .hostnameVerifier { _, _ -> true } // Geräte haben keinen Hostnamen, das Zertifikat wird gepinnt
            .connectTimeout(connectMs, TimeUnit.MILLISECONDS)
            .readTimeout(readMs, TimeUnit.MILLISECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val BINARY = "application/octet-stream".toMediaType()

    // ---------- Netz ----------

    /** Das aktuelle WLAN (auch ohne Internet oder bei aktivem VPN), sonst der eigene Hotspot, sonst null. */
    fun lanNetworks(context: Context): Flow<LanNetwork?> = callbackFlow {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val known = LinkedHashMap<Network, LanNetwork>()
        fun publish() { trySend(known.values.lastOrNull() ?: hotspot()) }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
                val ip = lp.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                val iface = lp.interfaceName?.let { name -> runCatching { NetworkInterface.getByName(name) }.getOrNull() }
                if (ip != null) known[network] = LanNetwork(network, iface, ip) else known.remove(network)
                publish()
            }
            override fun onLost(network: Network) {
                known.remove(network)
                publish()
            }
        }
        publish()
        cm.registerNetworkCallback(
            NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
            callback,
            Handler(Looper.getMainLooper()),
        )
        awaitClose { cm.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    /** Hotspot-Schnittstellen tauchen nicht als Network auf; Mobilfunk und VPN heißen anders. */
    private fun hotspot(): LanNetwork? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { ni -> ni.isUp && listOf("ap", "swlan", "softap", "wlan").any { ni.name.startsWith(it) } }
            .firstNotNullOfOrNull { ni ->
                ni.inetAddresses.toList().firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
                    ?.let { LanNetwork(null, ni, it) }
            }
    }.getOrNull()

    // ---------- Entdecken ----------

    /**
     * Liefert bestätigte Geräte, solange gesammelt wird. [LsServer] muss dabei laufen.
     * Ein Gerät gilt erst als gefunden, wenn es auf unsere eigene Anfrage antwortet.
     */
    fun discover(context: Context, lan: LanNetwork): Flow<LocalSendDevice> = channelFlow {
        val identity = LsIdentity.get(context)
        val ownIp = lan.ip.hostAddress.orEmpty()
        val group = InetAddress.getByName(GROUP)
        val found = AtomicBoolean(false)
        val permits = Semaphore(48)
        // Ein Gerät meldet sich oft mehrfach hintereinander – nicht jedes Mal zurückfragen.
        val recent = ConcurrentHashMap<String, Long>()

        suspend fun check(ip: String, port: Int, https: Boolean?) {
            if (ip == ownIp) return
            permits.withPermit { probe(identity, lan, ip, port, https) }?.let {
                found.set(true)
                send(it)
            }
        }
        fun heard(ip: String, port: Int, https: Boolean) {
            val now = System.currentTimeMillis()
            val last = recent.put("$ip:$port", now)
            if (last != null && now - last < 5_000) return
            if (recent.size > 512) recent.clear() // Flut von Absendern darf den Speicher nicht füllen
            launch(Dispatchers.IO) { check(ip, port, https) }
        }

        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        val multicastLock = wifi?.createMulticastLock("lumen-localsend")
            ?.apply { setReferenceCounted(false); runCatching { acquire() } }
        val socket = runCatching {
            MulticastSocket(null).apply {
                reuseAddress = true
                bind(InetSocketAddress(PORT))
                runCatching { lan.network?.bindSocket(this) }
                lan.iface?.let { networkInterface = it } // auch das Senden gezielt über das WLAN
                joinGroup(InetSocketAddress(group, PORT), lan.iface)
            }
        }.onFailure { DebugLog.log("LS", "Multicast nicht verfügbar: ${it.message}") }.getOrNull()

        // Geräte, die auf unsere Ankündigung antworten
        launch { LsServer.peers.collect { heard(it.ip, it.port, it.https) } }

        if (socket != null) {
            // Ankündigungen anderer Geräte
            launch(Dispatchers.IO) {
                val buffer = ByteArray(16 * 1024)
                while (isActive) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (e: IOException) {
                        return@launch
                    }
                    val json = runCatching { JSONObject(String(packet.data, 0, packet.length)) }.getOrNull() ?: continue
                    if (json.optString("fingerprint").equals(identity.fingerprint, ignoreCase = true)) continue
                    val port = json.optInt("port", PORT).takeIf { it in 1..65535 } ?: PORT
                    heard(packet.address.hostAddress ?: continue, port, json.optString("protocol") != "http")
                }
            }
            // Uns ankündigen: anfangs dicht hintereinander, danach nur noch gelegentlich
            launch(Dispatchers.IO) {
                var round = 0
                while (isActive) {
                    val payload = info(identity, LsServer.port).put("announce", true).put("announcement", true).toString().toByteArray()
                    runCatching { socket.send(DatagramPacket(payload, payload.size, group, PORT)) }
                    delay(when (round++) { 0 -> 400L; 1 -> 1_500L; else -> 10_000L })
                }
            }
        }

        // Direkte Abfrage, falls das WLAN Multicast blockiert. Wiederholt, bis etwas gefunden ist.
        launch(Dispatchers.IO) {
            val prefix = ownIp.substringBeforeLast('.')
            while (isActive && !found.get()) {
                coroutineScope {
                    (1..254).map { "$prefix.$it" }.filter { it != ownIp }.forEach { ip ->
                        launch { if (permits.withPermit { reachable(lan, ip) }) check(ip, PORT, null) }
                    }
                }
                delay(RESCAN_MS)
            }
        }

        awaitClose {
            runCatching { socket?.close() }
            runCatching { multicastLock?.release() }
        }
    }.flowOn(Dispatchers.IO)

    /** Schneller Vorab-Test: Ist der Port offen? Spart bei 253 Adressen fast alle TLS-Verbindungen. */
    private fun reachable(lan: LanNetwork, ip: String): Boolean = try {
        (lan.network?.socketFactory?.createSocket() ?: Socket()).use {
            it.connect(InetSocketAddress(ip, PORT), 1_000)
            true
        }
    } catch (e: IOException) {
        false
    }

    /** POST /register. [https] = null: erst verschlüsselt, bei TLS-Fehler unverschlüsselt. */
    private fun probe(identity: LsIdentity, lan: LanNetwork, ip: String, port: Int, https: Boolean?): LocalSendDevice? {
        for (secure in if (https != null) listOf(https) else listOf(true, false)) {
            val trust = PinningTrustManager()
            val request = Request.Builder()
                .url("${if (secure) "https" else "http"}://$ip:$port$API/register")
                .post(info(identity, LsServer.port).toString().toRequestBody(JSON))
                .build()
            try {
                client(identity, lan, trust, 2_000, 4_000).newCall(request).execute().use { r ->
                    if (!r.isSuccessful) return null
                    val json = JSONObject(r.peekBody(64 * 1024).string())
                    // Bei HTTPS zählt allein das Zertifikat, nicht der gemeldete Wert.
                    val fingerprint = if (secure) trust.seen ?: return null else json.text("fingerprint")
                    if (identity.fingerprint.equals(fingerprint, ignoreCase = true)) return null
                    return LocalSendDevice(
                        ip = ip,
                        port = port,
                        https = secure,
                        alias = json.text("alias") ?: ip,
                        deviceModel = json.text("deviceModel"),
                        deviceType = json.text("deviceType"),
                        fingerprint = fingerprint,
                    )
                }
            } catch (e: SSLException) {
                DebugLog.log("LS", "TLS-Fehler bei $ip: ${e.message}")
            } catch (e: Exception) {
                return null
            }
        }
        return null
    }

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).filterNot(Char::isISOControl).trim().take(60).ifBlank { null }

    // ---------- Senden ----------

    private val sending: MutableSet<SendHandle> = ConcurrentHashMap.newKeySet()

    /** Der Empfänger hat unsere Übertragung abgebrochen (POST /cancel an unseren Server). */
    internal fun onReceiverCancelled(ip: String, sessionId: String) {
        sending.filter { it.ip == ip && it.sessionId == sessionId }.forEach { it.cancel() }
    }

    /** Sagt der Gegenseite, dass eine Sitzung beendet ist. Vor der Annahme ist [sessionId] noch unbekannt. */
    internal fun notifyCancel(context: Context, lan: LanNetwork?, device: LocalSendDevice, sessionId: String?) {
        runCatching {
            val http = client(LsIdentity.get(context), lan, PinningTrustManager(device.fingerprint.takeIf { device.https }), 3_000, 3_000)
            val url = device.url("/cancel") + (sessionId?.let { "?sessionId=" + Uri.encode(it) } ?: "")
            http.newCall(Request.Builder().url(url).post(ByteArray(0).toRequestBody()).build()).execute().close()
        }
    }

    private fun LocalSendDevice.url(path: String) = "${if (https) "https" else "http"}://$ip:$port$API$path"

    /**
     * Sendet an ein Gerät. [onProgress] meldet (gesendete Bytes, Gesamtbytes, Index der Datei, Anzahl).
     * Wartet beim Vorbereiten bis zu 5 Minuten, bis der Empfänger annimmt.
     */
    suspend fun send(
        context: Context,
        lan: LanNetwork?,
        device: LocalSendDevice,
        items: List<SendItem>,
        pin: String?,
        handle: SendHandle,
        onProgress: (sent: Long, total: Long, fileIndex: Int, files: Int) -> Unit,
    ): SendResult = withContext(Dispatchers.IO) {
        handle.ip = device.ip
        sending += handle
        try {
            val result = transfer(context, lan, device, items, pin, handle, onProgress)
            if (handle.cancelled && result !is SendResult.Done) SendResult.Cancelled else result
        } finally {
            sending -= handle
            if (handle.cancelled) notifyCancel(context, lan, device, handle.sessionId)
        }
    }

    private fun transfer(
        context: Context,
        lan: LanNetwork?,
        device: LocalSendDevice,
        items: List<SendItem>,
        pin: String?,
        handle: SendHandle,
        onProgress: (Long, Long, Int, Int) -> Unit,
    ): SendResult {
        val identity = LsIdentity.get(context)
        val trust = PinningTrustManager(device.fingerprint.takeIf { device.https })
        val http = client(identity, lan, trust, 5_000, 5 * 60_000L)

        val files = JSONObject()
        items.forEach { item ->
            files.put(
                item.id,
                JSONObject()
                    .put("id", item.id)
                    .put("fileName", item.name)
                    .put("size", item.size)
                    .put("fileType", item.mime)
                    // Nur ein einzelner Text wird beim Empfänger als Nachricht angezeigt.
                    .apply { if (item is SendItem.Text && items.size == 1) put("preview", item.text) },
            )
        }
        val body = JSONObject().put("info", info(identity, LsServer.port)).put("files", files).toString()
        val prepareUrl = device.url("/prepare-upload") + (pin?.let { "?pin=" + Uri.encode(it) } ?: "")

        val tokens = HashMap<String, String>()
        try {
            handle.execute(http.newCall(Request.Builder().url(prepareUrl).post(body.toRequestBody(JSON)).build())).use { r ->
                when (r.code) {
                    200 -> {
                        val json = JSONObject(r.body?.string().orEmpty())
                        handle.sessionId = json.getString("sessionId")
                        json.optJSONObject("files")?.let { map -> map.keys().forEach { tokens[it] = map.getString(it) } }
                    }
                    204 -> return SendResult.Done
                    401 -> return SendResult.PinRequired
                    403 -> return SendResult.Rejected
                    409 -> return SendResult.Busy
                    429 -> return SendResult.Failed("Zu viele Versuche – bitte später noch einmal.")
                    else -> return SendResult.Failed("Empfänger meldet Fehler ${r.code}")
                }
            }
        } catch (e: Exception) {
            DebugLog.log("LS", "prepare-upload: ${e.javaClass.simpleName} ${e.message}")
            return SendResult.Failed(
                if (e is SSLException) "Sichere Verbindung fehlgeschlagen – Gerät neu suchen."
                else "Keine Verbindung zu ${device.alias}."
            )
        }

        // Nur angenommene Dateien senden (der Empfänger kann einzelne abwählen)
        val accepted = items.filter { it.id in tokens }
        if (accepted.isEmpty()) return SendResult.Rejected
        val total = accepted.sumOf { it.size }.coerceAtLeast(1)
        val sessionId = handle.sessionId.orEmpty()
        var sentBefore = 0L
        accepted.forEachIndexed { index, item ->
            if (handle.cancelled) return SendResult.Cancelled
            val url = device.url("/upload") + "?sessionId=${Uri.encode(sessionId)}&fileId=${Uri.encode(item.id)}" +
                "&token=${Uri.encode(tokens.getValue(item.id))}"
            val start = sentBefore
            onProgress(start, total, index, accepted.size)
            val upload = ProgressBody(context, item) { written -> onProgress(start + written, total, index, accepted.size) }
            val error = try {
                handle.execute(http.newCall(Request.Builder().url(url).post(upload).build())).use { r ->
                    if (r.isSuccessful) null else "Übertragung abgebrochen (${r.code}) bei ${item.name}"
                }
            } catch (e: Exception) {
                DebugLog.log("LS", "upload: ${e.javaClass.simpleName} ${e.message}")
                "Übertragung unterbrochen bei ${item.name}"
            }
            if (error != null) {
                // Sitzung beim Empfänger freigeben, sonst meldet er beim nächsten Versuch "belegt".
                if (!handle.cancelled) notifyCancel(context, lan, device, sessionId)
                return SendResult.Failed(error)
            }
            sentBefore += item.size
        }
        onProgress(total, total, accepted.lastIndex, accepted.size)
        return SendResult.Done
    }

    /** Streamt die Datei direkt aus dem ContentResolver (keine Kopie im Speicher) und meldet den Fortschritt. */
    private class ProgressBody(
        private val context: Context,
        private val item: SendItem,
        private val onWritten: (Long) -> Unit,
    ) : RequestBody() {
        override fun contentType() = BINARY
        override fun contentLength() = item.size.takeIf { it >= 0 } ?: -1L
        override fun writeTo(sink: BufferedSink) {
            val input = when (item) {
                is SendItem.Text -> item.bytes().inputStream()
                is SendItem.File -> context.contentResolver.openInputStream(item.uri) ?: error("Datei nicht lesbar")
            }
            input.source().use { source ->
                var written = 0L
                val buffer = okio.Buffer()
                var lastReport = 0L
                while (true) {
                    val read = source.read(buffer, 64 * 1024)
                    if (read == -1L) break
                    sink.write(buffer, read)
                    written += read
                    if (written - lastReport > 256 * 1024) {
                        lastReport = written
                        onWritten(written)
                    }
                }
                onWritten(written)
            }
        }
    }

    // ---------- Hilfen ----------

    /** Liest Name, Größe und Typ einer Datei; null, wenn sie nicht lesbar ist. */
    fun describe(context: Context, uri: Uri): SendItem.File? = runCatching {
        val resolver = context.contentResolver
        var name: String? = null
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        // Die Größe muss exakt stimmen. Die geöffnete Datei ist verlässlicher als die Angabe der
        // App; kennt sie niemand (z. B. Cloud-Dateien), wird einmal durchgezählt.
        val opened = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L
        if (opened >= 0) size = opened
        if (size < 0) {
            size = (resolver.openInputStream(uri) ?: error("Datei nicht lesbar")).use { input ->
                val buffer = ByteArray(64 * 1024)
                var count = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n == -1) break
                    count += n
                }
                count
            }
        }
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val fileName = (name ?: uri.lastPathSegment)?.substringAfterLast('/')?.ifBlank { null } ?: "Datei"
        SendItem.File(UUID.randomUUID().toString(), uri, fileName, size, mime)
    }.getOrNull()

    fun text(text: String) = SendItem.Text(UUID.randomUUID().toString(), text)
}

package app.lumen.launcher.localsend

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import app.lumen.launcher.system.DebugLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

const val APK_MIME = "application/vnd.android.package-archive"

class ReceivedFile(val uri: Uri, val name: String, val mime: String) {
    val isApk: Boolean get() = mime == APK_MIME
}

/** Was der Empfang gerade tut – wird im LocalSend-Fenster als Platte angezeigt. */
sealed interface Receive {
    data object Idle : Receive
    class Request(val id: String, val alias: String, val names: List<String>, val bytes: Long) : Receive
    class Receiving(val alias: String, val fraction: Float, val done: Int, val files: Int) : Receive
    class Done(val alias: String, val files: List<ReceivedFile>, val failed: Int) : Receive
    class Message(val alias: String, val text: String) : Receive
    class Failed(val text: String) : Receive
}

/**
 * Empfangs-Seite von LocalSend v2: kleiner HTTPS-Server, der auch für die Gerätesuche nötig ist
 * (andere Geräte beantworten unsere Ankündigung mit einem Aufruf von /register).
 *
 * Läuft nur, solange ein LocalSend-Fenster sichtbar ist, und lauscht nur auf der WLAN-Adresse.
 * Ein bereits angenommener Empfang darf noch zu Ende laufen. Ohne Zustimmung wird nichts gespeichert.
 */
object LsServer {

    /** Ein Gerät, das sich bei uns gemeldet hat – ungeprüft, die Suche fragt selbst zurück. */
    class Peer(val ip: String, val port: Int, val https: Boolean)

    private const val MAX_CONNECTIONS = 16
    private const val MAX_HEAD = 16 * 1024
    private const val MAX_JSON = 4 * 1024 * 1024
    private const val MAX_FILES = 2_000
    private const val IO_TIMEOUT_MS = 15_000
    private const val UPLOAD_TIMEOUT_MS = 30_000
    private const val DECISION_TIMEOUT_MS = 5 * 60_000L
    private const val STALL_TIMEOUT_MS = 60_000L
    private const val FOLDER = "Lumen"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connections = Semaphore(MAX_CONNECTIONS)
    private val lock = Any()

    // Durch [lock] geschützt
    private var users = 0
    private var socket: SSLServerSocket? = null
    private var boundTo: LanNetwork? = null
    private var session: Session? = null

    /** Tatsächlicher Port; weicht ab, wenn die LocalSend-App den Standard-Port schon belegt. */
    @Volatile var port: Int = LocalSend.PORT
        private set

    private val _state = MutableStateFlow<Receive>(Receive.Idle)
    val state: StateFlow<Receive> = _state.asStateFlow()

    private val _peers = MutableSharedFlow<Peer>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val peers: SharedFlow<Peer> = _peers.asSharedFlow()

    private val _apks = MutableStateFlow<List<ReceivedFile>>(emptyList())
    /** Empfangene APKs, für die das Installationsfenster noch geöffnet werden soll. */
    val apks: StateFlow<List<ReceivedFile>> = _apks.asStateFlow()
    fun installShown(file: ReceivedFile) = _apks.update { it - file }

    private class Slot(val id: String, val name: String, val size: Long, val mime: String, val sha256: String?) {
        val token = UUID.randomUUID().toString()
        var started = false
        var finished = false
    }

    private class Session(
        val ip: String,
        val sender: LocalSendDevice,
        val slots: Map<String, Slot>,
        val lan: LanNetwork?,
    ) {
        val id = UUID.randomUUID().toString()
        val decision = CompletableFuture<Boolean>()
        val total = slots.values.sumOf { it.size }.coerceAtLeast(1)
        val bytes = AtomicLong()
        val sockets: MutableSet<SSLSocket> = ConcurrentHashMap.newKeySet()
        val received = ArrayList<ReceivedFile>()
        var active = false
        @Volatile var lastActivity = System.currentTimeMillis()
    }

    // ---------- Start / Stopp ----------

    /** Startet den Server (bzw. hält ihn am Laufen). Zu jedem Aufruf gehört ein [release]. */
    fun acquire(context: Context, lan: LanNetwork) {
        val app = context.applicationContext
        val identity = LsIdentity.get(app)
        synchronized(lock) {
            users++
            if (socket != null && boundTo?.ip == lan.ip) return
            closeSocket()
            val factory = identity.sslContext(PinningTrustManager()).serverSocketFactory
            fun open(p: Int) = runCatching {
                (factory.createServerSocket() as SSLServerSocket).apply {
                    reuseAddress = true
                    try {
                        bind(InetSocketAddress(lan.ip, p))
                    } catch (e: IOException) {
                        close()
                        throw e
                    }
                    // Neuere Versionen weisen sich aus, ältere nicht – deshalb "want" statt "need".
                    wantClientAuth = true
                }
            }
            val server = open(LocalSend.PORT).recoverCatching { open(0).getOrThrow() }
                .onFailure { DebugLog.log("LS", "Server startet nicht: ${it.message}") }
                .getOrNull() ?: return
            socket = server
            boundTo = lan
            port = server.localPort
            thread(name = "localsend-accept", isDaemon = true) { acceptLoop(app, identity, server) }
        }
    }

    fun release() {
        val pending = synchronized(lock) {
            users = (users - 1).coerceAtLeast(0)
            if (users > 0) return
            stopIfUnused()
            session?.takeIf { !it.active }
        }
        // Niemand da, der zustimmen könnte
        pending?.decision?.complete(false)
    }

    /** Nur mit [lock] aufrufen. */
    private fun stopIfUnused() {
        if (users == 0 && session?.active != true) closeSocket()
    }

    private fun closeSocket() {
        runCatching { socket?.close() }
        socket = null
        boundTo = null
    }

    private fun acceptLoop(context: Context, identity: LsIdentity, server: SSLServerSocket) {
        while (!server.isClosed) {
            val client = try {
                server.accept() as SSLSocket
            } catch (e: IOException) {
                if (server.isClosed) return
                Thread.sleep(200) // z. B. kurzzeitig keine Dateideskriptoren frei
                continue
            }
            if (!connections.tryAcquire()) {
                runCatching { client.close() }
                continue
            }
            thread(name = "localsend-client", isDaemon = true) {
                try {
                    client.use { handle(context, identity, it) }
                } catch (e: Exception) {
                    DebugLog.log("LS", "Verbindung beendet: ${e.javaClass.simpleName} ${e.message}")
                } finally {
                    connections.release()
                }
            }
        }
    }

    // ---------- Bedienung aus der Oberfläche ----------

    fun answer(requestId: String, accept: Boolean) {
        synchronized(lock) { session?.takeIf { it.id == requestId } }?.decision?.complete(accept)
    }

    /** Laufenden Empfang abbrechen und dem Sender Bescheid geben. */
    fun cancel(context: Context) {
        val s = synchronized(lock) { session } ?: return
        if (!end(s, Receive.Failed("Empfang abgebrochen"))) return
        scope.launch { LocalSend.notifyCancel(context.applicationContext, s.lan, s.sender, s.id) }
    }

    /** Ergebnis wegtippen. Eine laufende Anfrage oder Übertragung bleibt davon unberührt. */
    fun dismiss() {
        synchronized(lock) { if (session == null) _state.value = Receive.Idle }
    }

    /** Beendet die Sitzung, falls sie noch läuft, und bricht offene Uploads ab. */
    private fun end(s: Session, result: Receive): Boolean {
        synchronized(lock) {
            if (session !== s) return false
            session = null
            // Was schon vollständig da ist, geht nicht verloren.
            _state.value = if (s.received.isEmpty()) result
            else Receive.Done(s.sender.alias, s.received.toList(), s.slots.size - s.received.size)
            stopIfUnused()
        }
        s.decision.complete(false)
        s.sockets.forEach { runCatching { it.close() } }
        return true
    }

    // ---------- HTTP ----------

    private class Request(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val body: InputStream,
    )

    private class HttpError(val code: Int, message: String) : Exception(message)

    private fun handle(context: Context, identity: LsIdentity, client: SSLSocket) {
        client.soTimeout = IO_TIMEOUT_MS
        client.startHandshake()
        val ip = client.inetAddress.hostAddress ?: return
        val input = BufferedInputStream(client.inputStream, 64 * 1024)
        try {
            val request = readRequest(input, client)
            val api = LocalSend.API
            when {
                request.method == "POST" && request.path == "$api/register" -> register(request, ip, identity, client)
                request.method == "GET" && request.path == "$api/info" -> respond(client, 200, LocalSend.info(identity, port))
                request.method == "POST" && request.path == "$api/prepare-upload" -> prepare(request, ip, client)
                request.method == "POST" && request.path == "$api/upload" -> upload(context, request, ip, client)
                request.method == "POST" && request.path == "$api/cancel" -> {
                    remoteCancel(ip, request.query["sessionId"])
                    respond(client, 200)
                }
                else -> throw HttpError(404, "Not found")
            }
        } catch (e: HttpError) {
            respond(client, e.code, JSONObject().put("message", e.message))
        }
    }

    private fun readRequest(input: InputStream, client: SSLSocket): Request {
        val lines = ArrayList<String>()
        var budget = MAX_HEAD
        while (true) {
            val line = readLine(input, budget)
            budget -= line.length + 2
            if (line.isEmpty()) break
            lines += line
        }
        val start = lines.firstOrNull()?.split(' ') ?: throw HttpError(400, "Bad request")
        if (start.size < 3) throw HttpError(400, "Bad request")
        val headers = lines.drop(1).associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':', "").trim() }
        val chunked = headers["transfer-encoding"]?.lowercase()?.contains("chunked") == true
        val length = headers["content-length"]?.let { it.toLongOrNull()?.takeIf { n -> n >= 0 } ?: throw HttpError(400, "Bad length") }
        if (headers["expect"]?.lowercase() == "100-continue") {
            client.outputStream.run { write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray()); flush() }
        }
        val target = start[1]
        val query = target.substringAfter('?', "").split('&').filter { '=' in it }
            .associate { Uri.decode(it.substringBefore('=')) to Uri.decode(it.substringAfter('=')) }
        return Request(
            start[0], target.substringBefore('?'), query,
            if (chunked) ChunkedInput(input) else FixedInput(input, length ?: 0L),
        )
    }

    private fun readLine(input: InputStream, max: Int): String {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c == -1) throw IOException("Verbindung geschlossen")
            if (c == '\n'.code) return sb.toString().removeSuffix("\r")
            if (sb.length >= max) throw HttpError(400, "Header too large")
            sb.append(c.toChar())
        }
    }

    /** Liest genau [left] Bytes; bricht die Verbindung vorher ab, ist das ein Fehler (keine halben Dateien). */
    private class FixedInput(private val source: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) == -1) -1 else it[0].toInt() and 0xFF }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left == 0L) return -1
            val n = source.read(b, off, minOf(len.toLong(), left).toInt())
            if (n == -1) throw IOException("Übertragung unvollständig")
            left -= n
            return n
        }
    }

    private class ChunkedInput(private val source: InputStream) : InputStream() {
        private var left = 0L
        private var first = true
        private var ended = false
        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) == -1) -1 else it[0].toInt() and 0xFF }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (ended) return -1
            if (left == 0L) {
                if (!first) readLine(source, 16)
                first = false
                left = readLine(source, 1024).substringBefore(';').trim().toLongOrNull(16)?.takeIf { it >= 0 }
                    ?: throw IOException("Ungültiger Block")
                if (left == 0L) {
                    while (readLine(source, MAX_HEAD).isNotEmpty()) Unit
                    ended = true
                    return -1
                }
            }
            val n = source.read(b, off, minOf(len.toLong(), left).toInt())
            if (n == -1) throw IOException("Übertragung unvollständig")
            left -= n
            return n
        }
    }

    private fun readJson(request: Request): JSONObject {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val n = request.body.read(buffer)
            if (n == -1) break
            if (out.size() + n > MAX_JSON) throw HttpError(413, "Too large")
            out.write(buffer, 0, n)
        }
        return runCatching { JSONObject(out.toString("UTF-8")) }.getOrElse { throw HttpError(400, "Invalid body") }
    }

    private fun respond(client: SSLSocket, code: Int, json: JSONObject? = null) {
        val body = json?.toString()?.toByteArray() ?: ByteArray(0)
        val head = buildString {
            append("HTTP/1.1 $code ${if (code < 400) "OK" else "Error"}\r\n")
            if (code != 204) {
                if (json != null) append("Content-Type: application/json; charset=utf-8\r\n")
                append("Content-Length: ${body.size}\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        client.outputStream.run { write(head.toByteArray() + body); flush() }
    }

    // ---------- Endpunkte ----------

    private fun register(request: Request, ip: String, identity: LsIdentity, client: SSLSocket) {
        val json = readJson(request)
        respond(client, 200, LocalSend.info(identity, port))
        if (!json.optString("fingerprint").equals(identity.fingerprint, ignoreCase = true)) {
            _peers.tryEmit(Peer(ip, json.port(), json.optString("protocol") != "http"))
        }
    }

    private fun JSONObject.port() = optInt("port", LocalSend.PORT).takeIf { it in 1..65535 } ?: LocalSend.PORT

    private fun prepare(request: Request, ip: String, client: SSLSocket) {
        val json = readJson(request)
        val info = json.optJSONObject("info") ?: throw HttpError(400, "Invalid body")
        val files = json.optJSONObject("files")?.takeIf { it.length() in 1..MAX_FILES } ?: throw HttpError(400, "Invalid body")

        // Weist sich der Sender mit einem Zertifikat aus, muss die gemeldete Kennung dazu passen.
        val proven = runCatching { sha256Hex(client.session.peerCertificates.first().encoded) }.getOrNull()
        if (proven != null && !proven.equals(info.optString("fingerprint"), ignoreCase = true)) {
            throw HttpError(403, "Fingerprint does not match the client certificate")
        }

        val alias = info.optString("alias").filterNot(Char::isISOControl).trim().take(60).ifBlank { ip }
        val sender = LocalSendDevice(
            ip = ip, port = info.port(), https = info.optString("protocol") != "http",
            alias = alias, deviceModel = null, deviceType = null, fingerprint = proven,
        )
        val slots = files.keys().asSequence().associateWith { id ->
            val f = files.optJSONObject(id) ?: throw HttpError(400, "Invalid body")
            val size = f.optLong("size", -1)
            if (size < 0) throw HttpError(400, "Invalid size")
            val (name, mime) = safeNameAndType(f.optString("fileName"), f.optString("fileType"))
            Slot(id, name, size, mime, if (f.isNull("sha256")) null else f.optString("sha256").ifBlank { null })
        }

        // Textnachricht: steht komplett in der Vorschau, es folgt keine Datei.
        val only = files.optJSONObject(slots.keys.first())
        val text = only?.takeIf { slots.size == 1 && !it.isNull("preview") && it.optString("fileType").startsWith("text") }
            ?.optString("preview")
        if (text != null && text.toByteArray().size.toLong() == slots.values.first().size) {
            synchronized(lock) {
                if (users == 0) throw HttpError(403, "Rejected")
                if (session != null) throw HttpError(409, "Blocked by another session")
                _state.value = Receive.Message(alias, text)
            }
            respond(client, 204)
            return
        }

        val s = synchronized(lock) {
            if (users == 0) throw HttpError(403, "Rejected")
            if (session != null) throw HttpError(409, "Blocked by another session")
            Session(ip, sender, slots, boundTo).also {
                session = it
                _state.value = Receive.Request(it.id, alias, slots.values.map(Slot::name), slots.values.sumOf(Slot::size))
            }
        }

        val accepted = try {
            awaitDecision(s, client)
        } catch (e: IOException) {
            end(s, Receive.Failed("$alias hat abgebrochen"))
            throw e
        }
        if (!accepted) {
            end(s, Receive.Idle)
            throw HttpError(403, "Rejected")
        }
        synchronized(lock) {
            if (session !== s) throw HttpError(403, "Rejected")
            s.active = true
            s.lastActivity = System.currentTimeMillis()
            _state.value = Receive.Receiving(alias, 0f, 0, slots.size)
        }
        scope.launch {
            while (synchronized(lock) { session === s }) {
                delay(5_000)
                if (System.currentTimeMillis() - s.lastActivity > STALL_TIMEOUT_MS) {
                    end(s, Receive.Failed("Verbindung zu $alias verloren"))
                }
            }
        }
        val tokens = JSONObject()
        slots.values.forEach { tokens.put(it.id, it.token) }
        try {
            respond(client, 200, JSONObject().put("sessionId", s.id).put("files", tokens))
        } catch (e: IOException) {
            end(s, Receive.Failed("Verbindung zu $alias verloren"))
            throw e
        }
    }

    /**
     * Wartet auf die Antwort des Nutzers. Bricht der Sender ab, schließt er nur die Verbindung –
     * das bemerken wir, indem wir zwischendurch kurz lesen.
     */
    private fun awaitDecision(s: Session, client: SSLSocket): Boolean {
        val deadline = System.currentTimeMillis() + DECISION_TIMEOUT_MS
        client.soTimeout = 300
        try {
            while (!s.decision.isDone) {
                if (System.currentTimeMillis() > deadline) return false
                try {
                    if (client.inputStream.read() == -1) throw IOException("Sender hat abgebrochen")
                } catch (e: SocketTimeoutException) {
                    // nichts Neues – weiter warten
                }
            }
        } finally {
            runCatching { client.soTimeout = IO_TIMEOUT_MS }
        }
        return s.decision.get()
    }

    private fun remoteCancel(ip: String, sessionId: String?) {
        val s = synchronized(lock) { session }
        // Vor der Annahme kennt der Sender die Sitzungs-ID noch nicht.
        if (s != null && s.ip == ip && (s.id == sessionId || (sessionId == null && !s.active))) {
            end(s, Receive.Failed("${s.sender.alias} hat abgebrochen"))
        } else if (sessionId != null) {
            LocalSend.onReceiverCancelled(ip, sessionId)
        }
    }

    private fun upload(context: Context, request: Request, ip: String, client: SSLSocket) {
        val (s, slot) = synchronized(lock) {
            val s = session?.takeIf { it.active && it.ip == ip && it.id == request.query["sessionId"] }
            val slot = s?.slots?.get(request.query["fileId"])
                ?.takeIf { !it.started && it.token == request.query["token"] }
            if (s == null || slot == null) throw HttpError(403, "Invalid token or IP address")
            slot.started = true
            s.sockets += client
            s to slot
        }
        client.soTimeout = UPLOAD_TIMEOUT_MS
        var result: ReceivedFile? = null
        try {
            result = save(context, s, slot, request.body)
        } catch (e: Exception) {
            DebugLog.log("LS", "Empfang fehlgeschlagen: ${e.javaClass.simpleName} ${e.message}")
            throw e as? HttpError ?: HttpError(500, "Could not save file")
        } finally {
            s.sockets -= client
            val keep = synchronized(lock) {
                slot.finished = true
                if (session !== s) return@synchronized false
                result?.let { s.received += it }
                val done = s.slots.values.count { it.finished }
                if (done == s.slots.size) {
                    session = null
                    _state.value = if (s.received.isEmpty()) Receive.Failed("Empfang fehlgeschlagen")
                    else Receive.Done(s.sender.alias, s.received.toList(), s.slots.size - s.received.size)
                    stopIfUnused()
                } else {
                    publishProgress(s)
                }
                true
            }
            // Während des Speicherns abgebrochen → Datei wieder entfernen, sonst bliebe sie unbemerkt liegen.
            if (!keep) result?.let { runCatching { context.contentResolver.delete(it.uri, null, null) } }
            else if (result?.isApk == true) _apks.update { it + result }
        }
        respond(client, 200)
    }

    /** Nur mit [lock] aufrufen. */
    private fun publishProgress(s: Session) {
        if (session !== s) return
        _state.value = Receive.Receiving(
            s.sender.alias,
            (s.bytes.get().toFloat() / s.total).coerceIn(0f, 1f),
            s.slots.values.count { it.finished },
            s.slots.size,
        )
    }

    // ---------- Speichern ----------

    /** Schreibt nach Download/Lumen (braucht ab Android 10 keine Berechtigung). Unvollständiges wird gelöscht. */
    private fun save(context: Context, s: Session, slot: Slot, body: InputStream): ReceivedFile {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, slot.name)
            put(MediaStore.MediaColumns.MIME_TYPE, slot.mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1) // für andere Apps unsichtbar, bis alles da ist
        }
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IOException("Speichern nicht möglich")
        try {
            val digest = slot.sha256?.let { MessageDigest.getInstance("SHA-256") }
            var written = 0L
            var reported = 0L
            (resolver.openOutputStream(uri) ?: throw IOException("Speichern nicht möglich")).use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = body.read(buffer)
                    if (n == -1) break
                    written += n
                    if (written > slot.size) throw HttpError(400, "More data than announced")
                    out.write(buffer, 0, n)
                    digest?.update(buffer, 0, n)
                    s.bytes.addAndGet(n.toLong())
                    s.lastActivity = System.currentTimeMillis()
                    if (written - reported > 512 * 1024) {
                        reported = written
                        synchronized(lock) { publishProgress(s) }
                    }
                }
            }
            if (written != slot.size) throw IOException("Größe passt nicht ($written statt ${slot.size})")
            if (digest != null && !digest.digest().joinToString("") { "%02x".format(it) }.equals(slot.sha256, ignoreCase = true)) {
                throw HttpError(422, "Checksum mismatch")
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return ReceivedFile(uri, slot.name, slot.mime)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    /**
     * Der Name kommt vom Sender: Ordner und Steuerzeichen entfernen, Länge begrenzen. Der Typ richtet
     * sich nach der Endung – sonst hängt Android eine zweite an. APKs werden an Endung oder Typ erkannt.
     */
    private fun safeNameAndType(rawName: String, rawType: String): Pair<String, String> {
        var name = rawName.substringAfterLast('/').substringAfterLast('\\')
            .filterNot { it.isISOControl() || it in "<>:\"|?*" || Character.getType(it) == Character.FORMAT.toInt() }
            .trim().trimStart('.').ifBlank { "Datei" }
        val type = rawType.substringBefore(';').trim().lowercase()
        if (type == APK_MIME && !name.endsWith(".apk", ignoreCase = true)) name += ".apk"
        val extension = name.substringAfterLast('.', "").takeIf { it.length in 1..10 }.orEmpty()
        val base = if (extension.isEmpty()) name else name.dropLast(extension.length + 1)
        name = base.take(80) + if (extension.isEmpty()) "" else ".$extension"
        val mime = when {
            extension.equals("apk", ignoreCase = true) -> APK_MIME
            extension.isEmpty() -> "application/octet-stream"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.lowercase()) ?: "application/octet-stream"
        }
        return name to mime
    }
}

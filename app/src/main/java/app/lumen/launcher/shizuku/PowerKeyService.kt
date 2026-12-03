package app.lumen.launcher.shizuku

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import androidx.annotation.Keep
import java.io.DataInputStream
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Androids Einstellung für den kurzen Druck auf die Ein/Aus-Taste. "0" = nichts tun, fehlt = normal. */
internal const val POWER_KEY_SETTING = "power_button_short_press"

/**
 * Helfer für die Standby-Taste, läuft mit Shell-Rechten in einem eigenen Prozess.
 *
 * Oberste Regel: Die normale Funktion der Taste ist nur abgeschaltet, solange dieser Helfer lebt
 * und mitliest. Endet er – auch hart –, stellt der Wächter sie sofort wieder her (siehe [startGuard]).
 *
 * Gelesen werden nur Seitentasten: Geräte mit höchstens [MAX_KEYS] Tasten und ohne Touch ([sideKeyDevices]).
 * Touchscreen und Tastaturen scheiden dadurch aus. Ausgewertet werden allein Ein/Aus, Lauter und Leiser,
 * alles andere wird sofort verworfen. Nichts wird gespeichert.
 */
@Keep
class PowerKeyService @Keep constructor(private val context: Context) : IPowerKeyService.Stub() {

    private val handler = Handler(HandlerThread("power-key").apply { start() }.looper)

    // Alles ab hier nur auf [handler]
    private var armed = false
    private var generation = 0
    private var guard: Process? = null
    private var callback: IPowerKeyCallback? = null
    private val callbackDied = IBinder.DeathRecipient { handler.post { callback = null } }

    private val volumeDown = HashSet<Int>()
    private var lastVolume = 0L
    private var powerDown = false
    private var downAt = 0L
    private var lastUp = 0L
    private var ignore = false
    private var wakeCheck: FutureTask<Long?>? = null
    private var ownCheck: FutureTask<Boolean>? = null
    private var pending = 0
    private var lastId = 0

    init {
        // Normales Beenden, z. B. durch Shizuku. Für alles andere gibt es den Wächter.
        Runtime.getRuntime().addShutdownHook(Thread { if (armed) restore() })
    }

    override fun destroy() {
        runCatching { disarm() }
        exitProcess(0)
    }

    override fun prepare(): String? = onHandler {
        val current = run("settings", "get", "global", POWER_KEY_SETTING)
        when {
            sideKeyDevices().none { KEY_POWER in it.keys } -> "Die Ein/Aus-Taste wurde nicht gefunden"
            lastWake() == null || runCatching { interactive() }.isFailure -> "Dieses Android wird nicht unterstützt"
            current != "null" && current != "0" -> "Die Taste ist schon anders eingestellt"
            else -> {
                run("pm", "grant", context.packageName, "android.permission.WRITE_SECURE_SETTINGS")
                run("appops", "set", context.packageName, "SYSTEM_ALERT_WINDOW", "allow")
                null
            }
        }
    }

    override fun arm(callback: IPowerKeyCallback?): Boolean = onHandler {
        this.callback?.let { old -> runCatching { old.asBinder().unlinkToDeath(callbackDied, 0) } }
        this.callback = callback?.takeIf { runCatching { it.asBinder().linkToDeath(callbackDied, 0) }.isSuccess }
        if (!armed) {
            // Reihenfolge zählt: erst alte Helfer weg, dann Wächter und Mitlesen, ganz zuletzt die Taste umstellen.
            endOtherHelpers()
            if (!startGuard()) return@onHandler false
            if (!startReading()) {
                stop()
                return@onHandler false
            }
            armed = true
        }
        // Auch wenn schon aktiv: Lumen stellt die Taste bei jedem Start vorsorglich zurück.
        run("settings", "put", "global", POWER_KEY_SETTING, "0")
        if (run("settings", "get", "global", POWER_KEY_SETTING) != "0") {
            stop()
            return@onHandler false
        }
        true
    }

    override fun disarm() = onHandler { stop() }

    override fun lock(id: Int) {
        handler.post { if (id == pending) sleepNow() }
    }

    override fun skip(id: Int) {
        handler.post { if (id == pending) pending = 0 }
    }

    // ---------- Sicherung ----------

    private fun restore() {
        run("settings", "delete", "global", POWER_KEY_SETTING)
    }

    private fun stop() {
        restore()
        armed = false
        generation++ // die Lese-Threads hören damit beim nächsten Ereignis auf
        pending = 0
        powerDown = false
        volumeDown.clear()
        guard?.let { old ->
            runCatching { old.outputStream.close() }
            runCatching { old.waitFor(2, TimeUnit.SECONDS) } // sonst könnte er ein neues Einschalten rückgängig machen
        }
        guard = null
    }

    /**
     * Es darf nur einen Helfer geben. Nach einem Neustart von Shizuku kann ein alter weiterlaufen, den
     * der neue Shizuku-Dienst nicht mehr kennt. Dessen Wächter stellt die Taste zurück, das muss
     * vorbei sein, bevor dieser Helfer sie umstellt.
     */
    private fun endOtherHelpers() {
        val name = context.packageName + ":powerkey"
        val others = run("ps", "-A", "-o", "PID,NAME").lineSequence()
            .map { it.trim().split(Regex("\\s+")) }
            .filter { it.size == 2 && it[1] == name }
            .mapNotNull { it[0].toIntOrNull() }
            .filter { it != android.os.Process.myPid() }
            .toList()
        if (others.isEmpty()) return
        others.forEach { android.os.Process.killProcess(it) }
        Thread.sleep(1_500)
    }

    private fun giveUp() {
        if (!armed) return
        stop()
        runCatching { callback?.onStopped() }
    }

    /**
     * Wartet an einer Pipe, die nur dieser Prozess offen hält. Endet er, egal wie, schließt der
     * Kernel sie, und der Wächter stellt die Taste zurück. Er fragt nichts ab und kostet keinen Akku.
     */
    private fun startGuard(): Boolean {
        val process = runCatching {
            ProcessBuilder("setsid", "sh", "-c", "read _; exec settings delete global $POWER_KEY_SETTING")
                .redirectErrorStream(true).start()
        }.getOrNull() ?: return false
        Thread.sleep(150)
        guard = process
        if (process.isAlive) return true
        guard = null
        return false
    }

    // ---------- Tasten ----------

    private class KeyDevice(val path: String, val keys: Set<Int>)

    /**
     * Höchstens [MAX_KEYS] Tasten, sonst keine Ereignisse, und mindestens eine aus [ALLOWED]. Eine fremde
     * Taste darf dabei sein: Beim Nothing Phone teilt sich „Lauter“ das Gerät mit einer weiteren Seitentaste.
     */
    private fun sideKeyDevices(): List<KeyDevice> {
        val found = ArrayList<KeyDevice>()
        var path: String? = null
        var keys = HashSet<Int>()
        var total = 0
        var clean = true
        var inKeys = false
        fun finish() {
            path?.let { if (clean && keys.isNotEmpty() && total <= MAX_KEYS) found += KeyDevice(it, keys) }
        }
        run("getevent", "-p").lineSequence().forEach { line ->
            val text = line.trim()
            if (text.startsWith("add device")) {
                finish()
                path = text.substringAfter(": ", "").takeIf { DEVICE_PATH.matches(it) }
                keys = HashSet()
                total = 0
                clean = true
                inKeys = false
                return@forEach
            }
            val type = EVENT_TYPE.find(text)
            if (type != null) {
                inKeys = type.groupValues[1] == "KEY"
                // REL und ABS wären Maus, Touchscreen oder Sensor. Einfache Tasten melden nur KEY.
                if (!inKeys) clean = false
            } else if (":" in text) {
                inKeys = false
            }
            if (inKeys) HEX_CODE.findAll(text.substringAfter("):")).forEach { m ->
                val code = m.value.toInt(16)
                total++
                if (code in ALLOWED) keys += code
            }
        }
        finish()
        return found
    }

    private fun startReading(): Boolean {
        val devices = sideKeyDevices()
        if (devices.none { KEY_POWER in it.keys }) return false
        val streams = devices.map { device ->
            runCatching { DataInputStream(FileInputStream(device.path)) }.getOrElse { return false }
        }
        val mine = ++generation
        streams.forEach { input ->
            thread(isDaemon = true, name = "keys") {
                val event = ByteArray(EVENT_SIZE)
                val data = ByteBuffer.wrap(event).order(ByteOrder.LITTLE_ENDIAN)
                val result = runCatching {
                    while (mine == generation) {
                        input.readFully(event)
                        val now = eventTime(data)
                        val type = data.getShort(EVENT_SIZE - 8).toInt()
                        val code = data.getShort(EVENT_SIZE - 6).toInt()
                        val value = data.getInt(EVENT_SIZE - 4)
                        if (type == EV_KEY && code in ALLOWED) handler.post { if (mine == generation) onKey(code, value, now) }
                    }
                }
                runCatching { input.close() }
                // Kann nicht mehr mitlesen: dann muss die Taste wieder normal funktionieren.
                if (result.isFailure) handler.post { if (mine == generation) giveUp() }
            }
        }
        return true
    }

    private fun onKey(code: Int, value: Int, now: Long) {
        if (code != KEY_POWER) {
            if (value == 1) {
                volumeDown += code
                lastVolume = now
                // Screenshot und andere Kombinationen
                if (powerDown) ignore = true
                cancelPending()
            } else if (value == 0) {
                volumeDown -= code
            }
            return
        }
        when (value) {
            1 -> {
                // Doppeldruck (Kamera) und mehrfaches Drücken (Notruf) übernimmt Android.
                val repeated = pending != 0 || now - lastUp < REPEAT_MS
                cancelPending()
                powerDown = true
                downAt = now
                // Reihenfolge zählt: Ist das Display jetzt schon an, dann war es das vorher oder dieser Druck hat es
                // gerade eingeschaltet. Im zweiten Fall steht das Aufwachen sicher im Bericht, denn der wird erst
                // danach abgefragt. Die Abfrage dauert rund 50 ms und ist beim Loslassen meist schon fertig.
                val on = runCatching { interactive() }.getOrElse {
                    giveUp()
                    return
                }
                wakeCheck = if (on) FutureTask<Long?> { lastWake() }.also { thread(isDaemon = true) { it.run() } } else null
                // Hat jemand die Taste inzwischen zurückgestellt, ist dieser Helfer übrig geblieben.
                ownCheck = if (on) FutureTask { run("settings", "get", "global", POWER_KEY_SETTING) == "0" }.also { thread(isDaemon = true) { it.run() } } else null
                ignore = !on || repeated || volumeDown.isNotEmpty() || now - lastVolume < CHORD_MS
            }
            0 -> {
                if (!powerDown) return
                powerDown = false
                lastUp = now
                if (ignore || now - downAt >= LONG_PRESS_MS) return
                val woke = runCatching { wakeCheck?.get(1, TimeUnit.SECONDS) }.getOrNull()
                wakeCheck = null
                val mine = runCatching { ownCheck?.get(1, TimeUnit.SECONDS) }.getOrNull()
                ownCheck = null
                if (mine == false) {
                    stop() // Android sperrt schon selbst
                    exitProcess(0)
                }
                // Unklar heißt: nicht sperren, sondern die normale Taste zurückgeben.
                if (woke == null) giveUp()
                // Hat dieser Druck das Display gerade erst eingeschaltet, darf er es nicht wieder ausschalten.
                else if (woke < downAt - WAKE_MARGIN_MS) press()
            }
        }
    }

    private fun press() {
        val id = ++lastId
        pending = id
        val target = callback
        if (target == null || runCatching { target.onPress(id) }.isFailure) sleepNow()
        else handler.postDelayed({ if (pending == id) sleepNow() }, ANSWER_MS) // Lumen antwortet nicht
    }

    private fun cancelPending() {
        val id = pending
        if (id == 0) return
        pending = 0
        runCatching { callback?.onCancel(id) }
    }

    private fun sleepNow() {
        pending = 0
        run("input", "keyevent", "223") // KEYCODE_SLEEP: nur aus, nie wieder an
    }

    // ---------- Android ----------

    private val power: Any by lazy { powerService() }

    @SuppressLint("PrivateApi")
    private fun powerService(): Any {
        val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
            .invoke(null, "power") as IBinder
        return Class.forName("android.os.IPowerManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, binder)!!
    }

    private fun interactive(): Boolean = power.javaClass.getMethod("isInteractive").invoke(power) as Boolean

    /**
     * Wann das Display zuletzt aufgewacht ist, gleiche Uhr wie [SystemClock.uptimeMillis].
     * Eine direkte Abfrage gibt es nur innerhalb des Systems, deshalb über den Bericht. null = nicht lesbar.
     */
    private fun lastWake(): Long? = LAST_WAKE.find(run("dumpsys", "power"))?.groupValues?.get(1)?.toLongOrNull()

    /**
     * Wann die Taste wirklich gedrückt wurde. Direkt nach dem Aufwachen kann dieser Prozess das Ereignis
     * erst spät lesen. Der Kernel stempelt mit der Uhrzeit, deshalb wird hier umgerechnet.
     */
    private fun eventTime(event: ByteBuffer): Long {
        val now = SystemClock.uptimeMillis()
        val wide = EVENT_SIZE == 24
        val seconds = if (wide) event.getLong(0) else event.getInt(0).toLong()
        val micros = if (wide) event.getLong(8) else event.getInt(4).toLong()
        val age = System.currentTimeMillis() - (seconds * 1_000 + micros / 1_000)
        return if (age in 0..5_000) now - age else now
    }

    /** Feste Programme mit einzelnen Argumenten, nie durch eine Shell. */
    private fun run(vararg command: String): String = runCatching {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        process.outputStream.close()
        val out = FutureTask { process.inputStream.bufferedReader().readText().trim() }
        thread(isDaemon = true) { out.run() }
        if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroyForcibly()
        out.get(1, TimeUnit.SECONDS)
    }.getOrDefault("")

    private fun <T> onHandler(block: () -> T): T {
        val task = FutureTask(block)
        handler.post(task)
        return task.get(20, TimeUnit.SECONDS)
    }

    private companion object {
        const val EV_KEY = 1
        const val KEY_VOLUMEDOWN = 114
        const val KEY_VOLUMEUP = 115
        const val KEY_POWER = 116
        val ALLOWED = setOf(KEY_VOLUMEDOWN, KEY_VOLUMEUP, KEY_POWER)

        /** struct input_event: Zeit (zwei longs), dann Typ, Code und Wert. */
        val EVENT_SIZE = if (android.os.Process.is64Bit()) 24 else 16

        const val MAX_KEYS = 3

        const val LONG_PRESS_MS = 480L
        const val REPEAT_MS = 400L
        const val CHORD_MS = 200L
        const val WAKE_MARGIN_MS = 700L
        const val ANSWER_MS = 700L

        val LAST_WAKE = Regex("mLastWakeTime=(\\d+)")
        val DEVICE_PATH = Regex("/dev/input/event\\d+")
        val EVENT_TYPE = Regex("^(?:events:\\s*)?([A-Z]+) \\([0-9a-f]{4}\\):")
        val HEX_CODE = Regex("\\b[0-9a-f]{4}\\b")
    }
}

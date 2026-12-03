package app.lumen.launcher.system

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.lumen.launcher.MainActivity
import app.lumen.launcher.R
import app.lumen.launcher.search.Command
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class TimerState { RUNNING, PAUSED, DONE }

/** [end] zählt in SystemClock.elapsedRealtime(): Ein Umstellen der Uhr verschiebt keinen Timer. */
@Immutable
data class LumenTimer(val id: Int, val total: Long, val state: TimerState, val end: Long, val remaining: Long) {
    fun left(now: Long): Long = when (state) {
        TimerState.RUNNING -> (end - now).coerceAtLeast(0)
        TimerState.PAUSED -> remaining
        TimerState.DONE -> 0
    }
}

@Immutable
data class Stopwatch(val running: Boolean = false, val start: Long = 0, val before: Long = 0, val laps: List<Long> = emptyList()) {
    fun elapsed(now: Long): Long = before + if (running) (now - start).coerceAtLeast(0) else 0
}

/**
 * Timer und Stoppuhr. Es läuft kein Dienst mit: Android weckt Lumen per Alarm, auch wenn es
 * beendet wurde. Nach einem Handy-Neustart plant Lumen laufende Timer beim Start neu ein.
 * Alles im Main-Thread verwenden.
 */
object Timers {
    internal const val ACTION_FIRE = "app.lumen.launcher.TIMER_FIRE"
    internal const val ACTION_STOP = "app.lumen.launcher.TIMER_STOP"
    internal const val EXTRA_ID = "id"
    private const val CHANNEL = "timer"
    private const val MAX = 10
    private const val MAX_LAPS = 99

    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private var boot = 0

    private val _timers = MutableStateFlow<List<LumenTimer>>(emptyList())
    val timers: StateFlow<List<LumenTimer>> = _timers.asStateFlow()

    private val _stopwatch = MutableStateFlow(Stopwatch())
    val stopwatch: StateFlow<Stopwatch> = _stopwatch.asStateFlow()

    val active: Boolean get() = _timers.value.isNotEmpty() || _stopwatch.value.running

    fun init(context: Context) {
        app = context.applicationContext
        prefs = app.getSharedPreferences("lumen_timers", Context.MODE_PRIVATE)
        boot = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, 0)
        load()
        _timers.value.filter { it.state == TimerState.RUNNING }.forEach(::schedule)
    }

    /** false, wenn schon zu viele Timer laufen. */
    fun start(millis: Long): Boolean {
        if (_timers.value.size >= MAX || millis < 1_000) return false
        val id = (_timers.value.maxOfOrNull { it.id } ?: 0) + 1
        val timer = LumenTimer(id, millis, TimerState.RUNNING, SystemClock.elapsedRealtime() + millis, millis)
        update(_timers.value + timer)
        schedule(timer)
        return true
    }

    fun pause(id: Int) = change(id) { t ->
        if (t.state != TimerState.RUNNING) return@change t
        alarms().cancel(fireIntent(id))
        t.copy(state = TimerState.PAUSED, remaining = t.left(SystemClock.elapsedRealtime()))
    }

    fun resume(id: Int) = change(id) { t ->
        if (t.state != TimerState.PAUSED) return@change t
        t.copy(state = TimerState.RUNNING, end = SystemClock.elapsedRealtime() + t.remaining).also(::schedule)
    }

    /** Verlängert um eine Minute; ein abgelaufener Timer läuft damit noch einmal eine Minute. */
    fun addMinute(id: Int) = change(id) { t ->
        val now = SystemClock.elapsedRealtime()
        when (t.state) {
            TimerState.PAUSED -> t.copy(total = t.total + 60_000, remaining = t.remaining + 60_000)
            TimerState.RUNNING -> t.copy(total = t.total + 60_000, end = t.end + 60_000).also(::schedule)
            TimerState.DONE -> {
                manager().cancel(CHANNEL, id)
                t.copy(total = 60_000, state = TimerState.RUNNING, end = now + 60_000).also(::schedule)
            }
        }
    }

    /** Beendet den Timer und, falls er klingelt, auch den Ton. */
    fun remove(id: Int) {
        alarms().cancel(fireIntent(id))
        manager().cancel(CHANNEL, id)
        update(_timers.value.filterNot { it.id == id })
    }

    internal fun fire(id: Int) {
        val timer = _timers.value.firstOrNull { it.id == id && it.state == TimerState.RUNNING } ?: return
        if (timer.left(SystemClock.elapsedRealtime()) > 1_500) {
            schedule(timer) // zu früh geweckt, z. B. weil er gerade verlängert wurde
            return
        }
        change(id) { it.copy(state = TimerState.DONE) }
        ring(timer)
    }

    // ---------- Stoppuhr ----------

    fun toggleStopwatch() {
        val now = SystemClock.elapsedRealtime()
        val s = _stopwatch.value
        _stopwatch.value = if (s.running) s.copy(running = false, before = s.elapsed(now)) else s.copy(running = true, start = now)
        store()
    }

    fun lap() {
        val s = _stopwatch.value
        if (!s.running || s.laps.size >= MAX_LAPS) return
        _stopwatch.value = s.copy(laps = s.laps + s.elapsed(SystemClock.elapsedRealtime()))
        store()
    }

    fun resetStopwatch() {
        _stopwatch.value = Stopwatch()
        store()
    }

    // ---------- Wecken & Klingeln ----------

    fun canNotify(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            manager().areNotificationsEnabled()

    private fun alarms() = app.getSystemService(AlarmManager::class.java)
    private fun manager() = app.getSystemService(NotificationManager::class.java)

    private fun intent(action: String, id: Int) = PendingIntent.getBroadcast(
        app, id,
        Intent(app, TimerReceiver::class.java).setAction(action).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun fireIntent(id: Int) = intent(ACTION_FIRE, id)

    @SuppressLint("MissingPermission") // USE_EXACT_ALARM bzw. SCHEDULE_EXACT_ALARM; sonst ungenauer Alarm
    private fun schedule(timer: LumenTimer) {
        val alarms = alarms()
        val pending = fireIntent(timer.id)
        val exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
        runCatching {
            check(exact)
            alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, timer.end, pending)
        }.onFailure {
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, timer.end, pending)
        }
    }

    @SuppressLint("MissingPermission") // wird mit canNotify() geprüft
    private fun ring(timer: LumenTimer) {
        if (!canNotify(app)) return
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: Settings.System.DEFAULT_NOTIFICATION_URI
        manager().createNotificationChannel(
            NotificationChannel(CHANNEL, "Timer", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(
                    sound,
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                )
                enableVibration(true)
            }
        )
        val open = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = intent(ACTION_STOP, timer.id)
        val notification = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle("Timer abgelaufen")
            .setContentText(Command.describe(timer.total))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .setDeleteIntent(stop)
            .addAction(0, "Stopp", stop)
            .setTimeoutAfter(3 * 60_000L) // klingelt nicht endlos weiter
            .build()
            .apply { flags = flags or Notification.FLAG_INSISTENT }
        manager().notify(CHANNEL, timer.id, notification)
    }

    // ---------- Speichern ----------

    private fun change(id: Int, block: (LumenTimer) -> LumenTimer) =
        update(_timers.value.map { if (it.id == id) block(it) else it })

    private fun update(list: List<LumenTimer>) {
        _timers.value = list
        store()
    }

    /** Vergangene Zeit seit dem Hochfahren → Uhrzeit. Nur für einen Neustart dazwischen nötig. */
    private fun toWall(elapsed: Long) = elapsed - SystemClock.elapsedRealtime() + System.currentTimeMillis()
    private fun fromWall(wall: Long) = wall - System.currentTimeMillis() + SystemClock.elapsedRealtime()

    private fun store() {
        val s = _stopwatch.value
        val json = JSONObject().put("boot", boot)
            .put("timers", JSONArray().apply {
                _timers.value.forEach {
                    put(
                        JSONObject().put("id", it.id).put("total", it.total).put("state", it.state.name)
                            .put("end", it.end).put("wall", toWall(it.end)).put("remaining", it.remaining)
                    )
                }
            })
            .put(
                "stopwatch",
                JSONObject().put("running", s.running).put("start", s.start).put("wall", toWall(s.start))
                    .put("before", s.before).put("laps", JSONArray(s.laps)),
            )
        prefs.edit { putString("state", json.toString()) }
    }

    private fun load() {
        val json = prefs.getString("state", null) ?: return
        runCatching {
            val root = JSONObject(json)
            val sameBoot = root.getInt("boot") == boot
            fun time(o: JSONObject, key: String) = if (sameBoot) o.getLong(key) else fromWall(o.getLong("wall"))
            val list = root.getJSONArray("timers")
            _timers.value = (0 until list.length()).map { i ->
                val o = list.getJSONObject(i)
                LumenTimer(o.getInt("id"), o.getLong("total"), TimerState.valueOf(o.getString("state")), time(o, "end"), o.getLong("remaining"))
            }
            val s = root.getJSONObject("stopwatch")
            val laps = s.getJSONArray("laps")
            _stopwatch.value = Stopwatch(
                s.getBoolean("running"), time(s, "start"), s.getLong("before"),
                (0 until laps.length()).map { laps.getLong(it) },
            )
            if (!sameBoot) store() // jetzt auf die neue Laufzeit bezogen
        }
    }
}

/** Nur für Lumens eigene Alarme und den Stopp-Knopf (nicht exportiert). */
class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(Timers.EXTRA_ID, -1)
        when (intent.action) {
            Timers.ACTION_FIRE -> Timers.fire(id)
            Timers.ACTION_STOP -> Timers.remove(id)
        }
    }
}

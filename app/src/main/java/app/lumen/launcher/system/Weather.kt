package app.lumen.launcher.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Temperatur immer in °C, Wind in km/h – umgerechnet wird erst bei der Anzeige (Einstellungen → Formate). */
data class Weather(val temperature: Int, val code: Int, val fetchedAt: Long, val windKmh: Double? = null)

enum class WeatherResult { OK, NO_PERMISSION, LOCATION_OFF, NO_LOCATION, NETWORK_ERROR }

/**
 * Wetter über Open-Meteo (kostenlos, ohne API-Key). Gesendet wird nur der auf
 * 2 Nachkommastellen gerundete Standort (~1 km). Ergebnis wird 30 Minuten gecacht.
 */
class WeatherRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("lumen_weather", Context.MODE_PRIVATE)
    private val _weather = MutableStateFlow(readCached())
    val weather: StateFlow<Weather?> = _weather.asStateFlow()

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** Jeder Ausgang wird gemeldet, damit die UI reagieren kann statt still nichts zu tun. */
    suspend fun refresh(force: Boolean = false): WeatherResult {
        if (!hasPermission()) return WeatherResult.NO_PERMISSION
        val current = _weather.value
        if (!force && current != null && System.currentTimeMillis() - current.fetchedAt < MAX_AGE_MS) {
            return WeatherResult.OK
        }
        val lm = context.getSystemService(LocationManager::class.java) ?: return WeatherResult.NO_LOCATION
        if (!LocationManagerCompat.isLocationEnabled(lm)) return WeatherResult.LOCATION_OFF
        val location = location(lm) ?: return WeatherResult.NO_LOCATION
        return runCatching { fetch(location) }.fold(
            onSuccess = { w ->
                _weather.value = w
                prefs.edit {
                    putInt("t", w.temperature); putInt("c", w.code); putLong("at", w.fetchedAt)
                    putFloat("w", (w.windKmh ?: -1.0).toFloat())
                }
                WeatherResult.OK
            },
            onFailure = { WeatherResult.NETWORK_ERROR },
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun location(lm: LocationManager): Location? {
        // "fused" zuerst: darüber liefern moderne Geräte (Google-Standortdienst) ihre Positionen.
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }
        val last = providers
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < MAX_LOCATION_AGE_MS) return last

        // Keine (aktuelle) Position gespeichert → einmal frisch orten.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return last
        val provider = providers.firstOrNull { p ->
            p != LocationManager.PASSIVE_PROVIDER && runCatching { lm.isProviderEnabled(p) }.getOrDefault(false)
        } ?: return last
        val fresh = withTimeoutOrNull(12_000) {
            suspendCancellableCoroutine<Location?> { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                runCatching {
                    lm.getCurrentLocation(provider, signal, context.mainExecutor) { if (cont.isActive) cont.resume(it) }
                }.onFailure { if (cont.isActive) cont.resume(null) }
            }
        }
        return fresh ?: last
    }

    private suspend fun fetch(location: Location): Weather = withContext(Dispatchers.IO) {
        val url = URL(
            String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code,wind_speed_10m",
                location.latitude, location.longitude,
            )
        )
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        try {
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val current = JSONObject(body).getJSONObject("current")
            Weather(
                temperature = current.getDouble("temperature_2m").roundToInt(),
                code = current.getInt("weather_code"),
                fetchedAt = System.currentTimeMillis(),
                windKmh = current.optDouble("wind_speed_10m").takeUnless { it.isNaN() },
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun readCached(): Weather? {
        if (!prefs.contains("at")) return null
        val wind = prefs.getFloat("w", -1f).takeIf { it >= 0f }?.toDouble()
        return Weather(prefs.getInt("t", 0), prefs.getInt("c", 0), prefs.getLong("at", 0), wind)
    }

    private companion object {
        const val MAX_AGE_MS = 30 * 60 * 1000L
        const val MAX_LOCATION_AGE_MS = 3 * 60 * 60 * 1000L
    }
}

/** WMO-Wettercode → grobe Kategorie (für Text & Icon in der UI). */
enum class WeatherKind { CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, SHOWERS, STORM }

fun weatherKind(code: Int): WeatherKind = when (code) {
    0 -> WeatherKind.CLEAR
    1, 2 -> WeatherKind.PARTLY
    3 -> WeatherKind.CLOUDY
    45, 48 -> WeatherKind.FOG
    in 51..57 -> WeatherKind.DRIZZLE
    in 61..67 -> WeatherKind.RAIN
    in 71..77, 85, 86 -> WeatherKind.SNOW
    in 80..82 -> WeatherKind.SHOWERS
    else -> if (code >= 95) WeatherKind.STORM else WeatherKind.CLOUDY
}

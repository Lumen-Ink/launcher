package app.lumen.launcher.net

import app.lumen.launcher.system.DebugLog
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Ein gemeinsamer HTTP-Client für Podcasts (Suche, Feeds, Audio) und LocalSend. */
object Http {
    /** Ehrliche eigene Kennung. */
    const val USER_AGENT = "LumenLauncher"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .addInterceptor { chain ->
            val request = chain.request()
            val response = chain.proceed(request)
            DebugLog.log("HTTP", "${response.code} ${request.method} ${request.url.host}")
            response
        }
        .build()

    /** Lädt eine Text-Ressource (RSS-Feed, JSON). */
    fun getText(url: String): String {
        val request = okhttp3.Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        client.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            return r.body?.string().orEmpty()
        }
    }
}

package app.lumen.launcher.data

import android.content.pm.ApplicationInfo

/** Die farbigen Platten im App-Stapel. Jede App landet automatisch in einer, verschiebbar per Long-Press. */
enum class Slab { SEHEN, REDEN, MACHEN, SPIELEN, SYSTEM }

object SlabClassifier {

    private val talk = listOf(
        "dialer", "contacts", "messag", "mms", "sms", "email", "mail", "whatsapp", "telegram",
        "signal", "threema", "discord", "slack", "teams", "skype", "zoom", "instagram", "facebook",
        "twitter", "snapchat", "reddit", "linkedin", "bluesky", "mastodon", "com.google.android.gm",
    )
    private val watch = listOf(
        "camera", "gallery", "photos", "music", "spotify", "netflix", "video",
        "player", "podcast", "twitch", "primevideo", "disney", "soundcloud", "deezer", "tiktok",
    )

    fun classify(info: ApplicationInfo): Slab {
        when (info.category) {
            ApplicationInfo.CATEGORY_GAME -> return Slab.SPIELEN
            ApplicationInfo.CATEGORY_VIDEO,
            ApplicationInfo.CATEGORY_AUDIO,
            ApplicationInfo.CATEGORY_IMAGE -> return Slab.SEHEN
            ApplicationInfo.CATEGORY_SOCIAL,
            ApplicationInfo.CATEGORY_NEWS -> return Slab.REDEN
            ApplicationInfo.CATEGORY_PRODUCTIVITY,
            ApplicationInfo.CATEGORY_MAPS -> return Slab.MACHEN
        }
        val pkg = info.packageName.lowercase()
        if (talk.any { pkg.contains(it) }) return Slab.REDEN
        if (watch.any { pkg.contains(it) }) return Slab.SEHEN
        if (pkg.contains("settings")) return Slab.SYSTEM
        return if (info.flags and ApplicationInfo.FLAG_SYSTEM != 0) Slab.SYSTEM else Slab.MACHEN
    }
}

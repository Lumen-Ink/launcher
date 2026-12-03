package app.lumen.launcher.dream

/*
 * Reine Logik des Ruhebildschirms, mit Unit-Tests.
 */

const val NIGHT_FROM_HOUR = 22
const val NIGHT_UNTIL_HOUR = 7

/** Nachts gibt es nur eine sehr dunkle Uhr. */
fun isNight(hour: Int): Boolean = hour >= NIGHT_FROM_HOUR || hour < NIGHT_UNTIL_HOUR

/**
 * Wo der Inhalt in dieser Minute steht, als Anteil (0..1) des freien Platzes in beide Richtungen.
 * Gegen Einbrennen: jede Minute eine deutlich andere Stelle, über die Zeit gleichmäßig verteilt (R2-Folge).
 */
fun dreamPosition(minute: Long): Pair<Float, Float> {
    val n = Math.floorMod(minute, 100_000L) + 1
    val x = (0.5 + n * 0.7548776662466927) % 1.0
    val y = (0.5 + n * 0.5698402909980532) % 1.0
    return x.toFloat() to y.toFloat()
}

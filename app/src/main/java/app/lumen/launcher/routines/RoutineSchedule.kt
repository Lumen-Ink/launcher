package app.lumen.launcher.routines

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/*
 * Reine Zeit- und Schwellenlogik der Ausführung – ohne Android, mit Unit-Tests.
 */

/** Nächster Zeitpunkt nach [now], zu dem einer der Uhrzeit-Auslöser an seinem Wochentag ansteht. */
fun nextRoutineTime(times: Collection<Trigger.Time>, now: LocalDateTime): LocalDateTime? =
    times.mapNotNull { t ->
        if (t.days.isEmpty() || t.minutes !in 0..1_439) return@mapNotNull null
        // Heute, falls noch nicht vorbei, sonst einer der nächsten sieben Tage.
        (0L..7L).asSequence()
            .map { now.toLocalDate().plusDays(it).atTime(t.minutes / 60, t.minutes % 60) }
            .firstOrNull { it.isAfter(now) && it.dayOfWeek in t.days }
    }.minOrNull()

/**
 * Wann Android für die Ortszeit [local] wecken soll. Zeitumstellung:
 * - Fällt [local] in die Lücke (02:30 beim Vorstellen), wird um die Lücke verschoben (03:30) – die Routine
 *   läuft also verspätet statt gar nicht; beim Wecken zählt weiter die geplante Ortszeit (siehe [firesAt]).
 * - Gibt es [local] zweimal (Zurückstellen), gilt das erste Mal; danach wird ab "jetzt" neu geplant, also
 *   für den nächsten Tag – die Routine läuft nur einmal.
 */
fun alarmInstant(local: LocalDateTime, zone: ZoneId): Instant = local.atZone(zone).toInstant()

/** Löst ein Uhrzeit-Auslöser zu diesem Zeitpunkt (auf die Minute genau) aus? */
fun Trigger.Time.firesAt(at: LocalDateTime): Boolean =
    at.hour * 60 + at.minute == minutes && at.dayOfWeek in days

/** Akku fällt unter die Schwelle: vorher mindestens [percent], jetzt darunter. Erste Messung ([before] = null) zählt nicht. */
fun crossedBelow(before: Int?, now: Int, percent: Int): Boolean = before != null && before >= percent && now < percent

package app.lumen.launcher.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchLogicTest {

    private fun calc(input: String, expected: String?) = assertEquals(input, expected, Calc.answer(input))
    private fun unit(input: String, expected: String?) = assertEquals(input, expected, Units.answer(input))

    @Test fun rechnet() {
        calc("12*4", "48"); calc("(8+2)/5", "2"); calc("2+3*4", "14"); calc("0,1+0,2", "0,3")
        calc("10/4", "2,5"); calc("1/3", "0,333333333333"); calc("7 x 8 =", "56"); calc("100:8", "12,5")
        calc("2 × 3 − 1", "5"); calc("5--2", "7"); calc("3 mal 4", "12"); calc("12 geteilt durch 4", "3")
    }

    @Test fun prozente() {
        calc("15% von 80", "12"); calc("80 + 15%", "92"); calc("100-20%", "80"); calc("50%", "0,5")
        calc("10%+5%", "0,15"); calc("200*10%", "20"); calc("15 Prozent von 80", "12"); calc("(100+50)+10%", "165")
    }

    @Test fun potenzenWurzelnKlammern() {
        calc("2^10", "1.024"); calc("2^3^2", "512"); calc("-2^2", "-4"); calc("(-2)^2", "4"); calc("2^-1", "0,5")
        calc("√9", "3"); calc("2√9", "6"); calc("2(3+4)", "14"); calc("wurzel 16 + 1", "5"); calc("2π", "6,28318530718")
        calc("4^0,5", "2")
    }

    @Test fun zahlenformate() {
        calc("1.000+1", "1.001"); calc("1.5+1", "2,5"); calc("1,5+1", "2,5"); calc("1.234,5+0", "1.234,5")
        calc("1,234.5+0", "1.234,5"); calc("0.125*8", "1"); calc("1000000*1000000", "1.000.000.000.000")
    }

    @Test fun ungueltigesGibtNichts() {
        listOf(
            "", "5", "-5", "1.000", "5/0", "0^-1", "√(-4)", "2+", "(2+3", "2+3)", "abc", "WhatsApp", "a+b", "12.10.2026",
            "1..2+3", "9^9999", "9^999^999", "999^999", "+", "()", "%", "(".repeat(100) + "1", "-".repeat(150) + "1",
        ).forEach { calc(it, null) }
    }

    @Test fun einheiten() {
        unit("5 km in Meilen", "3,106856 Meilen"); unit("20 °C in °F", "68 °F"); unit("68 F in C", "20 °C")
        unit("-40 °C in °F", "-40 °F"); unit("0 C in K", "273,15 K"); unit("100 km/h in mph", "62,137119 mph")
        unit("3 kg in Pfund", "6 Pfund (je 500 g)"); unit("3 kg in lb", "6,6138679 lb"); unit("10 zoll in cm", "25,4 cm")
        unit("1,5 h in min", "90 Minuten"); unit("2 gb in mb", "2.000 MB"); unit("1 ha in m²", "10.000 m²"); unit("5km nach m", "5.000 m")
    }

    @Test fun falscheEinheiten() {
        listOf("5 km in kg", "5 foo in bar", "km in meilen", "5 km", "-5 km in m", "-300 C in F", "App in Arbeit").forEach { unit(it, null) }
    }

    @Test fun schalter() {
        fun check(text: String, what: Switch, on: Boolean?) {
            val c = Command.parse(text) as? Command.Toggle
            assertEquals(text, what, c?.what); assertEquals(text, on, c?.on)
        }
        check("WLAN aus", Switch.WIFI, false); check("licht an", Switch.TORCH, true)
        check("Dunkelmodus", Switch.DARK, null); check("nicht stören ein", Switch.DND, true); check("mobile daten aus", Switch.DATA, false)
        assertFalse(Command.parse("wlan")!!.onEnter)
        assertTrue(Command.parse("wlan aus")!!.onEnter)
    }

    @Test fun timerBefehle() {
        mapOf(
            "timer 10" to 600L, "timer 10 min" to 600L, "Timer 90 s" to 90L, "timer 1:30" to 90L, "timer 1:00:00" to 3600L,
            "timer 1 h 30 min" to 5400L, "timer 1h30min" to 5400L, "timer 1 stunde und 5 minuten" to 3900L,
        ).forEach { (text, seconds) -> assertEquals(text, seconds * 1000, (Command.parse(text) as? Command.StartTimer)?.millis) }
        listOf("timer 0", "timer bald", "timer 25 h", "timer 10 äpfel", "timer 5 min morgen").forEach { assertNull(it, Command.parse(it)) }
    }

    @Test fun inhalteUndSeiten() {
        assertEquals("Milch KAUFEN", (Command.parse("todo Milch KAUFEN") as? Command.AddTodo)?.text)
        assertEquals("Idee: Neues", (Command.parse("Notiz: Idee: Neues") as? Command.AddNote)?.text)
        assertEquals(Page.CALCULATOR, (Command.parse("Rechner") as? Command.Open)?.page)
        assertEquals(Page.TIMER, (Command.parse("timer") as? Command.Open)?.page)
        assertEquals(Command.Lock, Command.parse("sperren"))
        listOf("WhatsApp", "w", "ein", "aus", "wlanaus", "Notizblock", "Kalender App").forEach { assertNull(it, Command.parse(it)) }
    }
}

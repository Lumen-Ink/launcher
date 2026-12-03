package app.lumen.launcher.search

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.pow

/**
 * Rechnet mit BigDecimal (0,1 + 0,2 ist wirklich 0,3). Versteht + − × ÷ ^ √ % π, Klammern,
 * "15 % von 80" und Aufschläge wie "80 + 15 %". Zahlen dürfen deutsch oder englisch geschrieben sein.
 */
object Calc {
    private val MC = MathContext(24, RoundingMode.HALF_UP)
    private val HUNDRED = BigDecimal(100)
    private val PI = BigDecimal("3.14159265358979323846264")
    private const val MAX_LENGTH = 160
    private const val MAX_DEPTH = 40
    private const val MAX_DIGITS = 300

    private sealed interface Token
    private class Num(val value: BigDecimal) : Token
    private class Op(val symbol: Char) : Token

    private val words = mapOf(
        "x" to '*', "mal" to '*', "von" to '*', "of" to '*', "durch" to '/', "geteilt" to '/',
        "plus" to '+', "minus" to '-', "hoch" to '^', "wurzel" to '√', "sqrt" to '√', "pi" to 'π', "prozent" to '%',
    )

    /** Ergebnis oder null, wenn es kein gültiger Ausdruck ist (auch bei Teilen durch null). */
    fun evaluate(input: String): BigDecimal? = tokens(input)?.let(::compute)

    /** Für die Suche: nur, wenn wirklich gerechnet wird. Eine einzelne Zahl ist keine Aufgabe. */
    fun answer(query: String): String? {
        val tokens = tokens(query) ?: return null
        if (tokens.none { it is Num || (it is Op && it.symbol == 'π') }) return null
        val calculates = (tokens.first() as? Op)?.symbol == '√' ||
            tokens.drop(1).any { it is Op && it.symbol in "+-*/^√%π" }
        return if (calculates) compute(tokens)?.let(::format) else null
    }

    /** Deutsch formatiert, gerundet auf 12 Stellen. Sehr große und kleine Zahlen mit Zehnerpotenz. */
    fun format(value: BigDecimal, digits: Int = 12): String {
        val v = value.round(MathContext(digits, RoundingMode.HALF_UP))
        if (v.signum() == 0) return "0"
        val exponent = v.precision() - v.scale() - 1
        val pattern = if (exponent >= 15 || exponent < -9) "0.###########E0" else "#,##0.####################"
        return DecimalFormat(pattern, DecimalFormatSymbols(Locale.GERMANY)).format(v)
    }

    /** "1.234,5", "1,234.5", "1,5" und "1.5". "1.000" ist deutsch gelesen tausend. */
    internal fun number(text: String): BigDecimal? {
        val dots = text.count { it == '.' }
        val commas = text.count { it == ',' }
        val plain = when {
            dots > 0 && commas > 0 ->
                if (text.lastIndexOf(',') > text.lastIndexOf('.')) text.replace(".", "").replace(',', '.')
                else text.replace(",", "")
            commas == 1 -> text.replace(',', '.')
            commas > 1 -> if (Regex("[1-9]\\d{0,2}(,\\d{3})+").matches(text)) text.replace(",", "") else return null
            Regex("[1-9]\\d{0,2}(\\.\\d{3})+").matches(text) -> text.replace(".", "")
            else -> text
        }
        return plain.takeIf { it.length <= 40 && it.any(Char::isDigit) }?.toBigDecimalOrNull()
    }

    private fun tokens(input: String): List<Token>? {
        val s = input.trim().removeSuffix("=").trim()
        if (s.isEmpty() || s.length > MAX_LENGTH) return null
        val out = ArrayList<Token>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c.isWhitespace() -> i++
                c in '0'..'9' || c == '.' || c == ',' -> {
                    val start = i
                    while (i < s.length && (s[i] in '0'..'9' || s[i] == '.' || s[i] == ',')) i++
                    out += Num(number(s.substring(start, i)) ?: return null)
                }
                c.isLetter() && c != 'π' -> {
                    val start = i
                    while (i < s.length && s[i].isLetter() && s[i] != 'π') i++
                    val word = s.substring(start, i).lowercase(Locale.ROOT)
                    // "geteilt durch" ist nur ein Geteilt-Zeichen
                    if (word == "durch" && (out.lastOrNull() as? Op)?.symbol == '/') continue
                    out += Op(words[word] ?: return null)
                }
                else -> {
                    out += Op(
                        when (c) {
                            '+', '-', '*', '/', '^', '(', ')', '%', '√', 'π' -> c
                            '−', '–' -> '-'
                            '×', '·', '∙' -> '*'
                            '÷', ':' -> '/'
                            else -> return null
                        }
                    )
                    i++
                }
            }
        }
        return out.ifEmpty { null }
    }

    private fun compute(tokens: List<Token>): BigDecimal? = try {
        Parser(tokens).parse()
    } catch (e: ArithmeticException) {
        null
    }

    private class Value(val number: BigDecimal, val percent: Boolean = false)

    private class Parser(private val tokens: List<Token>) {
        private var pos = 0
        private var depth = 0

        private fun fail(): Nothing = throw ArithmeticException()
        private fun peek(): Char? = (tokens.getOrNull(pos) as? Op)?.symbol
        private fun take(symbol: Char): Boolean = (peek() == symbol).also { if (it) pos++ }
        private fun check(v: BigDecimal): BigDecimal =
            if (v.signum() != 0 && kotlin.math.abs(v.precision().toLong() - v.scale()) > MAX_DIGITS) fail() else v

        fun parse(): BigDecimal = sum().number.also { if (pos != tokens.size) fail() }

        private inline fun <T> nested(block: () -> T): T {
            if (++depth > MAX_DEPTH) fail()
            return block().also { depth-- }
        }

        private fun sum(): Value = nested {
            var left = product()
            while (true) {
                val op = peek()
                if (op != '+' && op != '-') break
                pos++
                val right = product()
                // "80 + 15 %" meint 15 % von 80. "10 % + 5 %" bleibt eine normale Summe.
                val amount = if (right.percent && !left.percent) left.number.multiply(right.number, MC) else right.number
                val result = if (op == '+') left.number.add(amount, MC) else left.number.subtract(amount, MC)
                left = Value(check(result), left.percent && right.percent)
            }
            left
        }

        private fun product(): Value {
            var left = signed()
            while (true) {
                left = when {
                    take('*') -> Value(check(left.number.multiply(signed().number, MC)))
                    take('/') -> Value(check(left.number.divide(signed().number, MC)))
                    // 2(3+4), 2π und 2√9 ohne Malzeichen
                    peek() == '(' || peek() == 'π' || peek() == '√' -> Value(check(left.number.multiply(power().number, MC)))
                    else -> return left
                }
            }
        }

        private fun signed(): Value = nested {
            when {
                take('-') -> signed().let { Value(it.number.negate(), it.percent) }
                take('+') -> signed()
                else -> power()
            }
        }

        private fun power(): Value {
            var number = atom()
            if (take('^')) number = check(pow(number, signed().number)) // 2^3^2 = 2^(3^2)
            var percent = false
            while (take('%')) {
                number = number.divide(HUNDRED, MC)
                percent = true
            }
            return Value(number, percent)
        }

        private fun atom(): BigDecimal = nested {
            val token = tokens.getOrNull(pos) ?: fail()
            pos++
            when {
                token is Num -> token.value
                token !is Op -> fail()
                token.symbol == 'π' -> PI
                token.symbol == '√' -> atom().let { if (it.signum() < 0) fail() else it.sqrt(MC) }
                token.symbol == '(' -> sum().number.also { if (!take(')')) fail() }
                else -> fail()
            }
        }

        private fun pow(base: BigDecimal, exponent: BigDecimal): BigDecimal {
            val whole = runCatching { exponent.intValueExact() }.getOrNull()
            if (whole != null) {
                if (whole !in -999..999 || (whole < 0 && base.signum() == 0)) fail()
                return base.pow(whole, MC)
            }
            val result = base.toDouble().pow(exponent.toDouble())
            if (result.isNaN() || result.isInfinite()) fail()
            return BigDecimal(result, MathContext(15))
        }
    }
}

/** "5 km in Meilen", "20 °C in °F", "3 kg in Pfund". */
object Units {
    private enum class Kind { LENGTH, MASS, TEMPERATURE, VOLUME, SPEED, AREA, TIME, DATA }

    /** Basiswert = (Wert + [offset]) × [factor] */
    private class Unit(val kind: Kind, factor: String, val name: String, offset: String = "0") {
        val factor: BigDecimal = factor.split('/').let { p ->
            if (p.size == 2) BigDecimal(p[0]).divide(BigDecimal(p[1]), MathContext(30)) else BigDecimal(p[0])
        }
        val offset = BigDecimal(offset)
    }

    private val units = HashMap<String, Unit>()

    private fun add(kind: Kind, factor: String, name: String, vararg aliases: String, offset: String = "0") {
        val unit = Unit(kind, factor, name, offset)
        (aliases.toList() + name).forEach { units[it.lowercase(Locale.ROOT)] = unit }
    }

    init {
        add(Kind.LENGTH, "0.001", "mm", "millimeter")
        add(Kind.LENGTH, "0.01", "cm", "zentimeter")
        add(Kind.LENGTH, "1", "m", "meter", "metern")
        add(Kind.LENGTH, "1000", "km", "kilometer", "kilometern")
        add(Kind.LENGTH, "0.0254", "Zoll", "inch", "inches", "\"")
        add(Kind.LENGTH, "0.3048", "Fuß", "fuss", "ft", "feet")
        add(Kind.LENGTH, "0.9144", "Yard", "yards", "yd")
        add(Kind.LENGTH, "1609.344", "Meilen", "meile", "mi", "miles", "mile")
        add(Kind.LENGTH, "1852", "Seemeilen", "seemeile", "sm")

        add(Kind.MASS, "0.001", "mg", "milligramm")
        add(Kind.MASS, "1", "g", "gramm")
        add(Kind.MASS, "1000", "kg", "kilo", "kilos", "kilogramm")
        add(Kind.MASS, "1000000", "t", "tonne", "tonnen")
        add(Kind.MASS, "28.349523125", "oz", "unze", "unzen")
        // Bei uns 500 g. Das englische Pfund ist lb.
        add(Kind.MASS, "500", "Pfund (je 500 g)", "pfund")
        add(Kind.MASS, "453.59237", "lb", "lbs", "pound", "pounds")

        add(Kind.TEMPERATURE, "1", "°C", "c", "celsius", "grad", "grad celsius", offset = "0")
        add(Kind.TEMPERATURE, "5/9", "°F", "f", "fahrenheit", "grad fahrenheit", offset = "-32")
        add(Kind.TEMPERATURE, "1", "K", "kelvin", offset = "-273.15")

        add(Kind.VOLUME, "0.001", "ml", "milliliter")
        add(Kind.VOLUME, "0.01", "cl", "zentiliter")
        add(Kind.VOLUME, "1", "l", "liter", "litern")
        add(Kind.VOLUME, "1000", "m³", "m3", "kubikmeter")
        add(Kind.VOLUME, "3.785411784", "US-Gallonen", "gallone", "gallonen", "gal")

        add(Kind.SPEED, "1", "m/s")
        add(Kind.SPEED, "1/3.6", "km/h", "kmh", "kph")
        add(Kind.SPEED, "0.44704", "mph")
        add(Kind.SPEED, "1852/3600", "Knoten", "kn")

        add(Kind.AREA, "1", "m²", "m2", "qm", "quadratmeter")
        add(Kind.AREA, "10000", "ha", "hektar")
        add(Kind.AREA, "1000000", "km²", "km2", "quadratkilometer")

        add(Kind.TIME, "1", "Sekunden", "s", "sek", "sekunde")
        add(Kind.TIME, "60", "Minuten", "min", "minute")
        add(Kind.TIME, "3600", "Stunden", "h", "std", "stunde")
        add(Kind.TIME, "86400", "Tage", "tag", "tagen", "d")
        add(Kind.TIME, "604800", "Wochen", "woche")

        add(Kind.DATA, "1", "Byte", "b", "bytes")
        add(Kind.DATA, "1000", "kB")
        add(Kind.DATA, "1000000", "MB")
        add(Kind.DATA, "1000000000", "GB")
        add(Kind.DATA, "1000000000000", "TB")
        add(Kind.DATA, "1048576", "MiB")
        add(Kind.DATA, "1073741824", "GiB")
    }

    private val pattern = Regex("""^\s*([-−]?[\d.,]+)\s*(.+?)\s+(?:in|nach|zu|to)\s+(.+?)\s*\??\s*$""", RegexOption.IGNORE_CASE)

    fun answer(query: String): String? {
        if (query.length > 60) return null
        val m = pattern.find(query) ?: return null
        val raw = m.groupValues[1].replace('−', '-')
        val amount = Calc.number(raw.removePrefix("-")) ?: return null
        val value = if (raw.startsWith("-")) amount.negate() else amount
        val from = unit(m.groupValues[2]) ?: return null
        val to = unit(m.groupValues[3]) ?: return null
        if (from.kind != to.kind) return null
        if (value.signum() < 0 && from.kind != Kind.TEMPERATURE) return null
        val mc = MathContext(30)
        val base = value.add(from.offset).multiply(from.factor, mc)
        // Kälter als der absolute Nullpunkt gibt es nicht (etwas Spielraum für die Rundung).
        if (from.kind == Kind.TEMPERATURE && base < BigDecimal("-273.1500001")) return null
        val result = base.divide(to.factor, mc).subtract(to.offset).setScale(12, RoundingMode.HALF_UP)
        return Calc.format(result, digits = 8) + " " + to.name
    }

    private fun unit(text: String) = units[text.trim().lowercase(Locale.ROOT)]
}

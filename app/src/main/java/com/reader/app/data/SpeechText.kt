package com.reader.app.data

import java.util.Locale

/** Версия подготовки текста для Silero API: меняет ключ кэша синтеза. */
const val SPEECH_TEXT_VERSION = 4

/**
 * Готовит текст к синтезу через Silero API:
 * - применяет пользовательский словарь произношения;
 * - сохраняет и нормализует ударения (`+` перед гласной);
 * - раскрывает сокращения, инициалы, числа, даты, века, проценты и дроби;
 * - переводит римские цифры и латиницу/греческие буквы в кириллицу.
 *
 * Сервер Silero пропускает латиницу и цифры, если они не превращены в слова,
 * поэтому такая подготовка заметно улучшает произношение.
 */
fun prepareSpeechText(text: String, pronunciation: String = ""): String {
    if (text.isBlank()) return ""
    var value = text
    value = applySpeechDictionary(value, pronunciation)
    value = normalizeStressMarks(value)
    value = replaceAbbreviations(value)
    value = replaceSymbols(value)
    value = convertOrdinalSuffixes(value)
    value = convertRomanNumerals(value)
    value = convertDates(value)
    value = convertYearsAndCenturies(value)
    value = convertPercents(value)
    value = convertDecimals(value)
    value = convertIntegers(value)
    value = translateForeignScripts(value)
    value = cleanupSpeechText(value)
    return value.trim()
}

// ---------- Пользовательский словарь ----------

/**
 * Применяет словарь вида «слово=как произносить» (по одному правилу в строке).
 * Совпадение по целым словам без учёта регистра; ключи длиннее применяются раньше.
 * Пустая правая часть удаляет слово из озвучки.
 */
fun applySpeechDictionary(text: String, pronunciation: String): String {
    val rules = parseSpeechDictionary(pronunciation)
    if (rules.isEmpty()) return text
    var result = text
    rules.forEach { (from, to) ->
        val pattern = "(?<![\\p{L}\\p{N}_])" + Regex.escape(from) + "(?![\\p{L}\\p{N}_])"
        result = Regex(pattern, RegexOption.IGNORE_CASE).replace(result) { to }
    }
    return result
}

/** Разбирает словарь в список пар «слово → произношение» для редактора настроек. */
fun parseSpeechDictionaryRows(raw: String): List<Pair<String, String>> =
    raw.lineSequence().mapNotNull { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return@mapNotNull null
        val separator = trimmed.indexOf('=')
        if (separator <= 0) return@mapNotNull null
        val from = trimmed.substring(0, separator).trim()
        val replacement = trimmed.substring(separator + 1).trim()
        if (from.isEmpty()) null else from to replacement
    }.toList()

/** Собирает пары редактора обратно в хранимый формат «слово=произношение». */
fun formatSpeechDictionaryRows(rows: List<Pair<String, String>>): String =
    rows.mapNotNull { (word, replacement) ->
        val from = word.trim()
        if (from.isEmpty()) null else "$from=${replacement.trim()}"
    }.joinToString("\n")

private fun parseSpeechDictionary(raw: String): List<Pair<String, String>> =
    parseSpeechDictionaryRows(raw).sortedByDescending { it.first.length }

/** Превращает знак ударения после гласной (`а́`) в понятный Silero `+` перед гласной. */
private fun normalizeStressMarks(text: String): String {
    if (!text.contains('\u0301')) return text
    val out = StringBuilder(text.length)
    var i = 0
    while (i < text.length) {
        val ch = text[i]
        if (i + 1 < text.length && text[i + 1] == '\u0301' && ch.isRussianVowel()) {
            out.append('+').append(ch)
            i += 2
        } else {
            out.append(ch)
            i++
        }
    }
    return out.toString()
}

/** Убирает знаки ударения: системный TTS понимает обычный текст, а не разметку Silero. */
fun stripSpeechStressMarks(text: String): String {
    val normalized = normalizeStressMarks(text)
    return Regex("\\+(?=[аеёиоуыэюяАЕЁИОУЫЭЮЯ])").replace(normalized, "")
}

private fun Char.isRussianVowel(): Boolean = this in "аеёиоуыэюяАЕЁИОУЫЭЮЯ"

// ---------- Сокращения и инициалы ----------

private fun replaceWholeWord(text: String, pattern: String, replacement: String): String =
    Regex(
        "(?<![\\p{L}\\p{N}_])(?:$pattern)(?![\\p{L}\\p{N}_])",
        RegexOption.IGNORE_CASE,
    ).replace(text) { replacement }

private fun replaceAbbreviations(input: String): String {
    var text = input

    // Составные сокращения — раньше однословных.
    listOf(
        "т\\.\\s*е\\." to "то есть",
        "т\\.\\s*к\\." to "так как",
        "т\\.\\s*д\\." to "так далее",
        "т\\.\\s*п\\." to "тому подобное",
        "т\\.\\s*н\\." to "так называемый",
        "напр\\." to "например",
        "см\\." to "смотри",
        "ср\\." to "сравни",
        "ок\\." to "около",
        "и\\s+др\\." to "и другие",
        "др\\." to "другие",
        "и\\s+пр\\." to "и прочее",
        "гл\\." to "глава",
        "кн\\." to "книга",
        "ч\\." to "часть",
        "т\\." to "том",
        "разд\\." to "раздел",
        "рис\\." to "рисунок",
        "табл\\." to "таблица",
        "стр\\." to "страница",
        "им\\." to "имени",
        "проф\\." to "профессор",
        "акад\\." to "академик",
        "доц\\." to "доцент",
        "ул\\." to "улица",
        "кв\\." to "квартира",
        "руб\\." to "рублей",
        "коп\\." to "копеек",
        "тыс\\." to "тысяч",
        "млрд\\.?" to "миллиардов",
        "млн\\.?" to "миллионов",
        "трлн\\.?" to "триллионов",
        "кг" to "килограммов",
        "км" to "километров",
        "см" to "сантиметров",
        "мм" to "миллиметров",
    ).forEach { (pattern, replacement) ->
        text = replaceWholeWord(text, pattern, replacement)
    }

    // Годы и века с сокращениями «г.», «в.» и т. п.
    text = Regex(
        "(?<![\\p{L}\\p{N}])(в|во)\\s+(\\d{3,4})\\s+г\\.",
        RegexOption.IGNORE_CASE,
    ).replace(text) { m -> "${m.groupValues[1]} ${m.groupValues[2]} году" }
    text = Regex(
        "(?<![\\p{L}\\p{N}])(\\d{3,4})\\s+г\\.(?=\\s|$|[.,;:!?])",
    ).replace(text) { m -> "${m.groupValues[1]} года" }
    text = Regex(
        "(?<![\\p{L}\\p{N}])(г\\.)\\s*([А-ЯЁ][а-яё-]+)",
    ).replace(text) { m -> "город ${m.groupValues[2]}" }
    text = replaceWholeWord(text, "гг\\.", "годы")
    text = replaceWholeWord(text, "г\\.", "год")

    text = Regex(
        "(?<![\\p{L}\\p{N}])(в|во)\\s+(\\d{1,2}|[IVXLCDM]+)\\s+в\\.",
        RegexOption.IGNORE_CASE,
    ).replace(text) { m -> "${m.groupValues[1]} ${m.groupValues[2]} веке" }
    text = Regex(
        "(?<![\\p{L}\\p{N}])(\\d{1,2}|[IVXLCDM]+)\\s+вв\\.",
        RegexOption.IGNORE_CASE,
    ).replace(text) { m -> "${m.groupValues[1]} века" }
    text = Regex(
        "(?<![\\p{L}\\p{N}])(\\d{1,2}|[IVXLCDM]+)\\s+в\\.",
        RegexOption.IGNORE_CASE,
    ).replace(text) { m -> "${m.groupValues[1]} век" }
    text = replaceWholeWord(text, "в\\.", "век")

    // «с. 15», «д. 3» — только перед числом, чтобы не ломать «с. Иваново».
    text = Regex("(?<![\\p{L}\\p{N}])с\\.(?=\\s*\\d)").replace(text, "страница ")
    text = Regex("(?<![\\p{L}\\p{N}])д\\.(?=\\s*\\d)").replace(text, "дом ")

    return expandInitials(text)
}

private val INITIAL_LETTER_NAMES = mapOf(
    'А' to "а", 'Б' to "бэ", 'В' to "вэ", 'Г' to "гэ", 'Д' to "дэ",
    'Е' to "е", 'Ё' to "ё", 'Ж' to "жэ", 'З' to "зэ", 'И' to "и",
    'Й' to "и краткое", 'К' to "ка", 'Л' to "эл", 'М' to "эм", 'Н' to "эн",
    'О' to "о", 'П' to "пэ", 'Р' to "эр", 'С' to "эс", 'Т' to "тэ",
    'У' to "у", 'Ф' to "эф", 'Х' to "ха", 'Ц' to "цэ", 'Ч' to "че",
    'Ш' to "ша", 'Щ' to "ща", 'Ъ' to "твёрдый знак", 'Ы' to "ы",
    'Ь' to "мягкий знак", 'Э' to "э", 'Ю' to "ю", 'Я' to "я",
)

/** «Л. Н. Толстой» → «эл эн Толстой»: инициалы читаются названиями букв. */
private fun expandInitials(input: String): String =
    Regex(
        "(?<![\\p{L}\\p{N}])([А-ЯЁ])\\.(?=\\s*(?:[А-ЯЁ]\\.|[А-ЯЁ][а-яё]))",
    ).replace(input) { match ->
        val name = INITIAL_LETTER_NAMES[match.groupValues[1].first()]
        if (name != null) "$name " else match.value
    }

private fun replaceSymbols(input: String): String {
    var text = input
    text = text.replace("№", " номер ")
    text = text.replace("§", " параграф ")
    text = text.replace("°C", " градусов Цельсия")
    text = text.replace("°С", " градусов Цельсия")
    text = text.replace("°", " градусов")
    text = text.replace("&", " и ")
    text = text.replace("±", " плюс-минус ")
    text = text.replace("×", " умножить на ")
    text = text.replace("÷", " разделить на ")
    text = text.replace("=", " равно ")
    text = text.replace("‰", " промилле")
    return text
}

// ---------- Грамматика числительных ----------

private enum class GramGender { Masculine, Feminine, Neuter, Plural }
private enum class GramCase { Nom, Gen, Dat, Acc, Ins, Prep }

private val CARDINAL_UNITS = mapOf(
    GramGender.Masculine to listOf("", "один", "два", "три", "четыре", "пять", "шесть", "семь", "восемь", "девять"),
    GramGender.Feminine to listOf("", "одна", "две", "три", "четыре", "пять", "шесть", "семь", "восемь", "девять"),
    GramGender.Neuter to listOf("", "одно", "два", "три", "четыре", "пять", "шесть", "семь", "восемь", "девять"),
    GramGender.Plural to listOf("", "один", "два", "три", "четыре", "пять", "шесть", "семь", "восемь", "девять"),
)

private val CARDINAL_TEENS = listOf(
    "десять", "одиннадцать", "двенадцать", "тринадцать", "четырнадцать",
    "пятнадцать", "шестнадцать", "семнадцать", "восемнадцать", "девятнадцать",
)

private val CARDINAL_TENS = listOf(
    "", "", "двадцать", "тридцать", "сорок", "пятьдесят",
    "шестьдесят", "семьдесят", "восемьдесят", "девяносто",
)

private val CARDINAL_HUNDREDS = listOf(
    "", "сто", "двести", "триста", "четыреста",
    "пятьсот", "шестьсот", "семьсот", "восемьсот", "девятьсот",
)

private val ORDINAL_UNITS = mapOf(
    1 to "первый", 2 to "второй", 3 to "третий", 4 to "четвёртый", 5 to "пятый",
    6 to "шестой", 7 to "седьмой", 8 to "восьмой", 9 to "девятый",
)

private val ORDINAL_SMALL = mapOf(
    10 to "десятый", 11 to "одиннадцатый", 12 to "двенадцатый", 13 to "тринадцатый",
    14 to "четырнадцатый", 15 to "пятнадцатый", 16 to "шестнадцатый",
    17 to "семнадцатый", 18 to "восемнадцатый", 19 to "девятнадцатый",
)

private val ORDINAL_TENS = mapOf(
    2 to "двадцатый", 3 to "тридцатый", 4 to "сороковой", 5 to "пятидесятый",
    6 to "шестидесятый", 7 to "семидесятый", 8 to "восьмидесятый", 9 to "девяностый",
)

private val ORDINAL_HUNDREDS = mapOf(
    1 to "сотый", 2 to "двухсотый", 3 to "трёхсотый", 4 to "четырёхсотый",
    5 to "пятисотый", 6 to "шестисотый", 7 to "семисотый",
    8 to "восьмисотый", 9 to "девятисотый",
)

private val ROUND_THOUSAND_ORDINALS = mapOf(
    1000 to "тысячный", 2000 to "двухтысячный", 3000 to "трёхтысячный",
    4000 to "четырёхтысячный", 5000 to "пятитысячный", 6000 to "шеститысячный",
    7000 to "семитысячный", 8000 to "восьмитысячный", 9000 to "девятитысячный",
    10000 to "десятитысячный",
)

private fun russianPlural(n: Long, one: String, few: String, many: String): String {
    val mod100 = (n % 100).toInt()
    val mod10 = (n % 10).toInt()
    return when {
        mod100 in 11..14 -> many
        mod10 == 1 -> one
        mod10 in 2..4 -> few
        else -> many
    }
}

private fun cardinalUnder1000(n: Int, gender: GramGender): String {
    val parts = mutableListOf<String>()
    val hundreds = n / 100
    if (hundreds > 0) parts += CARDINAL_HUNDREDS[hundreds]
    val rest = n % 100
    when {
        rest == 0 -> { }
        rest < 10 -> parts += CARDINAL_UNITS.getValue(gender)[rest]
        rest < 20 -> parts += CARDINAL_TEENS[rest - 10]
        else -> {
            val tens = rest / 10
            val units = rest % 10
            parts += CARDINAL_TENS[tens]
            if (units > 0) parts += CARDINAL_UNITS.getValue(gender)[units]
        }
    }
    return parts.joinToString(" ")
}

private fun scaleWords(group: Long, scale: Long, one: String, few: String, many: String): String {
    val gender = if (scale == 1_000L) GramGender.Feminine else GramGender.Masculine
    val words = if (scale == 1_000L && group == 1L) {
        ""
    } else {
        cardinalUnder1000(group.toInt(), gender)
    }
    val noun = russianPlural(group, one, few, many)
    return if (words.isEmpty()) noun else "$words $noun"
}

private fun cardinalWords(n: Long, gender: GramGender = GramGender.Masculine): String {
    if (n == 0L) return "ноль"
    val parts = mutableListOf<String>()
    var rest = n
    val billions = rest / 1_000_000_000L
    if (billions > 0) {
        parts += scaleWords(billions, 1_000_000_000L, "миллиард", "миллиарда", "миллиардов")
        rest %= 1_000_000_000L
    }
    val millions = rest / 1_000_000L
    if (millions > 0) {
        parts += scaleWords(millions, 1_000_000L, "миллион", "миллиона", "миллионов")
        rest %= 1_000_000L
    }
    val thousands = rest / 1_000L
    if (thousands > 0) {
        parts += scaleWords(thousands, 1_000L, "тысяча", "тысячи", "тысяч")
        rest %= 1_000L
    }
    if (rest > 0) parts += cardinalUnder1000(rest.toInt(), gender)
    return parts.joinToString(" ")
}

private fun inflectOrdinal(base: String, gender: GramGender, case: GramCase): String {
    if (base == "третий") {
        return when (gender) {
            GramGender.Masculine -> when (case) {
                GramCase.Nom, GramCase.Acc -> "третий"
                GramCase.Gen -> "третьего"
                GramCase.Dat -> "третьему"
                GramCase.Ins -> "третьим"
                GramCase.Prep -> "третьем"
            }
            GramGender.Feminine -> when (case) {
                GramCase.Nom -> "третья"
                GramCase.Gen, GramCase.Dat, GramCase.Ins, GramCase.Prep -> "третьей"
                GramCase.Acc -> "третью"
            }
            GramGender.Neuter -> when (case) {
                GramCase.Nom, GramCase.Acc -> "третье"
                GramCase.Gen -> "третьего"
                GramCase.Dat -> "третьему"
                GramCase.Ins -> "третьим"
                GramCase.Prep -> "третьем"
            }
            GramGender.Plural -> when (case) {
                GramCase.Nom, GramCase.Acc -> "третьи"
                GramCase.Gen, GramCase.Prep -> "третьих"
                GramCase.Dat -> "третьим"
                GramCase.Ins -> "третьими"
            }
        }
    }
    val stem = base.dropLast(2)
    return when (gender) {
        GramGender.Masculine -> when (case) {
            GramCase.Nom, GramCase.Acc -> base
            GramCase.Gen -> stem + "ого"
            GramCase.Dat -> stem + "ому"
            GramCase.Ins -> stem + "ым"
            GramCase.Prep -> stem + "ом"
        }
        GramGender.Feminine -> when (case) {
            GramCase.Nom -> stem + "ая"
            GramCase.Gen, GramCase.Dat, GramCase.Ins, GramCase.Prep -> stem + "ой"
            GramCase.Acc -> stem + "ую"
        }
        GramGender.Neuter -> when (case) {
            GramCase.Nom, GramCase.Acc -> stem + "ое"
            GramCase.Gen -> stem + "ого"
            GramCase.Dat -> stem + "ому"
            GramCase.Ins -> stem + "ым"
            GramCase.Prep -> stem + "ом"
        }
        GramGender.Plural -> when (case) {
            GramCase.Nom, GramCase.Acc -> stem + "ые"
            GramCase.Gen, GramCase.Prep -> stem + "ых"
            GramCase.Dat -> stem + "ым"
            GramCase.Ins -> stem + "ыми"
        }
    }
}

private fun ordinalUnder1000(n: Int, gender: GramGender, case: GramCase): String {
    val hundreds = n / 100
    val rest = n % 100
    val parts = mutableListOf<String>()
    if (rest == 0) {
        val base = ORDINAL_HUNDREDS[hundreds] ?: return cardinalUnder1000(n, gender)
        return inflectOrdinal(base, gender, case)
    }
    if (hundreds > 0) parts += CARDINAL_HUNDREDS[hundreds]
    if (rest >= 20) {
        val tens = rest / 10
        val units = rest % 10
        if (units == 0) {
            parts += inflectOrdinal(ORDINAL_TENS.getValue(tens), gender, case)
        } else {
            parts += CARDINAL_TENS[tens]
            parts += inflectOrdinal(ORDINAL_UNITS.getValue(units), gender, case)
        }
    } else if (rest >= 10) {
        parts += inflectOrdinal(ORDINAL_SMALL.getValue(rest), gender, case)
    } else {
        parts += inflectOrdinal(ORDINAL_UNITS.getValue(rest), gender, case)
    }
    return parts.joinToString(" ")
}

private fun ordinalWords(
    n: Int,
    gender: GramGender = GramGender.Masculine,
    case: GramCase = GramCase.Nom,
): String {
    if (n <= 0) return inflectOrdinal("нулевой", gender, case)
    if (n >= 1_000_000) return cardinalWords(n.toLong(), gender)
    if (n >= 1000) {
        val thousands = n / 1000
        val rest = n % 1000
        if (rest == 0) {
            val base = ROUND_THOUSAND_ORDINALS[n]
            if (base != null) return inflectOrdinal(base, gender, case)
            return cardinalWords(n.toLong(), gender)
        }
        val prefix = scaleWords(thousands.toLong(), 1_000L, "тысяча", "тысячи", "тысяч")
        return "$prefix ${ordinalUnder1000(rest, gender, case)}"
    }
    return ordinalUnder1000(n, gender, case)
}

/** Определяет род по следующему слову для 1/2: «одна книга», «две книги», «одно окно». */
private val MASCULINE_EXCEPTIONS = setOf(
    "мужчина", "юноша", "дядя", "папа", "дедушка", "слуга", "коллега",
    "судья", "воевода", "староста", "молодчина", "детина", "парнишка",
    "день", "пень", "путь", "гость", "гвоздь", "дождь", "огонь", "конь",
    "рубль", "словарь", "календарь", "секретарь", "лагерь", "учитель",
    "писатель", "читатель", "портфель", "корабль", "руль", "июнь", "июль",
)

private fun guessNumberGender(nextWordRaw: String, lastDigit: Int): GramGender {
    val word = nextWordRaw.trimStart { !it.isLetter() }.lowercase(Locale.ROOT)
    if (word.isEmpty()) return GramGender.Masculine
    if (lastDigit == 2) {
        return when {
            word.endsWith("ые") || word.endsWith("ие") -> GramGender.Feminine
            word.endsWith("ых") || word.endsWith("их") -> GramGender.Masculine
            word.endsWith("ы") || word.endsWith("и") -> GramGender.Feminine
            else -> GramGender.Masculine
        }
    }
    if (lastDigit != 1) return GramGender.Masculine
    if (word in MASCULINE_EXCEPTIONS) return GramGender.Masculine
    return when {
        word.endsWith("ая") || word.endsWith("яя") -> GramGender.Feminine
        word.endsWith("ое") || word.endsWith("ее") -> GramGender.Neuter
        word.endsWith("ый") || word.endsWith("ий") || word.endsWith("ой") -> GramGender.Masculine
        word.endsWith("ость") || word.endsWith("есть") || word.endsWith("знь") ||
            word.endsWith("чь") || word.endsWith("шь") || word.endsWith("жь") ||
            word.endsWith("щь") -> GramGender.Feminine
        word.endsWith("тель") || word.endsWith("арь") || word.endsWith("ень") ||
            word.endsWith("онь") || word.endsWith("ырь") || word.endsWith("й") ->
            GramGender.Masculine

        word.endsWith("ь") -> GramGender.Feminine
        word.endsWith("а") || word.endsWith("я") -> GramGender.Feminine
        word.endsWith("о") || word.endsWith("е") || word.endsWith("ё") -> GramGender.Neuter
        else -> GramGender.Masculine
    }
}

private val RUSSIAN_MONTHS =
    "январ[яь]|феврал[яь]|марта|апрел[яь]|ма[яй]|июн[яь]|июл[яь]|" +
        "августа|сентябр[яь]|октябр[яь]|ноябр[яь]|декабр[яь]"

// ---------- Даты, годы, века ----------

private fun convertDates(input: String): String =
    Regex(
        "(?<![\\p{L}\\p{N}])(\\d{1,2})\\s+($RUSSIAN_MONTHS)(?:\\s+(\\d{4})(?:\\s+года)?)?(?![\\p{L}])",
        RegexOption.IGNORE_CASE,
    ).replace(input) { match ->
        val day = match.groupValues[1].toIntOrNull() ?: return@replace match.value
        val month = match.groupValues[2]
        val dayText = ordinalWords(day, GramGender.Masculine, GramCase.Gen)
        val year = match.groupValues[3]
        if (year.isNotEmpty()) {
            val yearValue = year.toIntOrNull() ?: return@replace match.value
            val yearText = ordinalWords(yearValue, GramGender.Masculine, GramCase.Gen)
            "$dayText $month $yearText года"
        } else {
            "$dayText $month"
        }
    }

private fun convertYearsAndCenturies(input: String): String {
    var text = Regex(
        "(?<![\\p{L}\\p{N}])(\\d{3,4})\\s+" +
            "(год|году|года|годом|годы|годов|годах|годе)(?![\\p{L}])",
        RegexOption.IGNORE_CASE,
    ).replace(input) { match ->
        val year = match.groupValues[1].toIntOrNull() ?: return@replace match.value
        val keyword = match.groupValues[2]
        val (gender, case) = grammarForKeyword(keyword, input, match.range.first)
        "${ordinalWords(year, gender, case)} $keyword"
    }
    text = Regex(
        "(?<![\\p{L}\\p{N}])(\\d{1,2})\\s+" +
            "(век|веке|века|веку|веком|веки|веков|веках)(?![\\p{L}])",
        RegexOption.IGNORE_CASE,
    ).replace(text) { match ->
        val century = match.groupValues[1].toIntOrNull() ?: return@replace match.value
        val keyword = match.groupValues[2]
        val (gender, case) = grammarForKeyword(keyword, text, match.range.first)
        "${ordinalWords(century, gender, case)} $keyword"
    }
    return text
}

private fun grammarForKeyword(
    keyword: String,
    input: String,
    startIndex: Int,
): Pair<GramGender, GramCase> {
    val w = keyword.lowercase(Locale.ROOT)
    val gender = when {
        w.startsWith("глав") || w.startsWith("част") || w.startsWith("книг") ||
            w.startsWith("песн") || w.startsWith("сцен") -> GramGender.Feminine

        w.startsWith("действ") -> GramGender.Neuter
        else -> GramGender.Masculine
    }
    val before = input.substring(0, startIndex).trimEnd()
    val prevWord = before.substringAfterLast(' ').trim('(', '«', '"', '„').lowercase(Locale.ROOT)
    val nounCase = when (w) {
        "век", "год", "том", "глава", "часть", "книга", "песнь", "сцена",
        "действие", "отдел", "раздел", "веки", "годы", "томы", "главы",
        "части", "книги", "песни", "сцены", "действия", "отделы", "разделы" -> GramCase.Nom

        "века", "года", "тома", "главы", "части", "книги", "песни", "сцены",
        "действия", "отдела", "раздела" -> GramCase.Gen

        "веке", "годе", "томе", "главе", "книге", "песне", "сцене",
        "действии", "отделе", "разделе" -> GramCase.Prep

        "году" -> if (prevWord == "к" || prevWord == "ко") GramCase.Dat else GramCase.Prep
        "веку" -> GramCase.Dat
        "тому", "главе", "книге", "песне", "сцене", "действию", "отделу",
        "разделу" -> GramCase.Dat

        "веком", "годом", "томом", "главой", "частью", "книгой", "песней",
        "сценой", "действием", "отделом", "разделом" -> GramCase.Ins

        "веков", "годов", "томов", "глав", "частей", "книг", "песен", "сцен",
        "действий", "отделов", "разделов" -> GramCase.Gen

        "веках", "годах", "томах", "главах", "частях", "книгах", "песнях",
        "сценах", "действиях" -> GramCase.Prep

        else -> GramCase.Nom
    }
    val isPlural = w in setOf(
        "веки", "годы", "томы", "главы", "части", "книги", "песни", "сцены",
        "действия", "отделы", "разделы", "веков", "годов", "томов", "глав",
        "частей", "книг", "песен", "сцен", "действий", "отделов", "разделов",
        "веках", "годах", "томах", "главах", "частях", "книгах", "песнях",
        "сценах", "действиях",
    )
    return if (isPlural) GramGender.Plural to nounCase else gender to nounCase
}

// ---------- Римские цифры ----------

private fun romanToInt(raw: String): Int? {
    if (raw.isEmpty() || raw.length > 15) return null
    var total = 0
    var previous = 0
    for (ch in raw.reversed()) {
        val value = when (ch) {
            'I' -> 1
            'V' -> 5
            'X' -> 10
            'L' -> 50
            'C' -> 100
            'D' -> 500
            'M' -> 1000
            else -> return null
        }
        if (value < previous) total -= value else {
            total += value
            previous = value
        }
    }
    if (total !in 1..3999) return null
    return total.takeIf { intToRoman(it) == raw }
}

private fun intToRoman(number: Int): String {
    val values = listOf(
        1000 to "M", 900 to "CM", 500 to "D", 400 to "CD",
        100 to "C", 90 to "XC", 50 to "L", 40 to "XL",
        10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I",
    )
    var n = number
    val out = StringBuilder()
    for ((value, symbol) in values) {
        while (n >= value) {
            out.append(symbol)
            n -= value
        }
    }
    return out.toString()
}

private fun convertRomanNumerals(input: String): String {
    var text = input
    val keywords =
        "(?:" +
            "век|веке|века|веку|веком|веки|веков|веках|" +
            "год|году|года|годом|годы|годов|годах|годе|" +
            "том|томе|тома|тому|томом|томы|томов|томах|" +
            "глава|главе|главы|главу|главой|глав|часть|части|частью|частей|" +
            "книга|книге|книги|книгу|книгой|книг|песнь|песни|песней|песен|" +
            "сцена|сцене|сцены|сценой|сцен|действие|действии|действия|действием|действий|" +
            "отдел|отделе|отдела|отделом|отделов|раздел|разделе|раздела|разделом|разделов" +
            ")"

    // «XIX век», «в XIX веке»
    text = Regex(
        "(?<![\\p{L}\\p{N}])([IVXLCDM]+)(\\s+)($keywords)(?![\\p{L}])",
        RegexOption.IGNORE_CASE,
    ).replace(text) { match ->
        val token = match.groupValues[1]
        if (token != token.uppercase(Locale.ROOT)) return@replace match.value
        val value = romanToInt(token) ?: return@replace match.value
        val keyword = match.groupValues[3]
        val (gender, case) = grammarForKeyword(keyword, text, match.range.first)
        "${ordinalWords(value, gender, case)}${match.groupValues[2]}$keyword"
    }

    // «глава II», «том III»
    text = Regex(
        "(?<![\\p{L}\\p{N}])($keywords)(\\s+)([IVXLCDM]+)(?![\\p{L}])",
        RegexOption.IGNORE_CASE,
    ).replace(text) { match ->
        val token = match.groupValues[3]
        if (token != token.uppercase(Locale.ROOT)) return@replace match.value
        val value = romanToInt(token) ?: return@replace match.value
        val keyword = match.groupValues[1]
        val (gender, case) = grammarForKeyword(keyword, text, match.range.first)
        "$keyword${match.groupValues[2]}${ordinalWords(value, gender, case)}"
    }

    // «Петр I», «Карл V»
    text = Regex(
        "(?<![\\p{L}\\p{N}])([А-ЯЁ][а-яё]+)(\\s+)([IVXLCDM]+)(?![\\p{L}])",
    ).replace(text) { match ->
        val token = match.groupValues[3]
        if (token != token.uppercase(Locale.ROOT)) return@replace match.value
        val value = romanToInt(token) ?: return@replace match.value
        "${match.groupValues[1]}${match.groupValues[2]}${ordinalWords(value)}"
    }

    // Оставшиеся римские числа из двух и более букв.
    text = Regex("(?<![\\p{L}\\p{N}])([IVXLCDM]{2,})(?![\\p{L}])").replace(text) { match ->
        val token = match.groupValues[1]
        val value = romanToInt(token) ?: return@replace match.value
        ordinalWords(value)
    }
    return text
}

// ---------- Числа с дефисными окончаниями ----------

private fun convertOrdinalSuffixes(input: String): String =
    Regex(
        "(?<![\\p{L}\\p{N}])(\\d+)-(й|ый|ой|ий|я|ая|е|ое|ье|ые|ие|го|ого|его|" +
            "му|ому|ему|м|ом|ем|ым|им|х|ых|их|ю|ую)(?![\\p{L}])",
        RegexOption.IGNORE_CASE,
    ).replace(input) { match ->
        val number = match.groupValues[1].toIntOrNull() ?: return@replace match.value
        val suffix = match.groupValues[2].lowercase(Locale.ROOT)
        val nextWord = Regex("\\s*([\\p{L}]+)")
            .find(input, match.range.last + 1)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)
            ?: ""
        if (suffix == "х" && number in 2..4 && !nextWord.startsWith("год") &&
            !nextWord.startsWith("век")
        ) {
            val genitive = when (number) {
                2 -> "двух"
                3 -> "трёх"
                else -> "четырёх"
            }
            return@replace genitive
        }
        val gender: GramGender
        val case: GramCase
        when (suffix) {
            "й", "ый", "ой", "ий" -> { gender = GramGender.Masculine; case = GramCase.Nom }
            "я", "ая" -> { gender = GramGender.Feminine; case = GramCase.Nom }
            "е" -> {
                val looksPlural = number >= 10 && (
                    nextWord.endsWith("ы") || nextWord.endsWith("и") ||
                        nextWord.endsWith("ые") || nextWord.endsWith("ие")
                    )
                if (looksPlural) {
                    gender = GramGender.Plural
                    case = GramCase.Nom
                } else {
                    gender = GramGender.Neuter
                    case = GramCase.Nom
                }
            }
            "ое", "ье" -> { gender = GramGender.Neuter; case = GramCase.Nom }
            "ые", "ие" -> { gender = GramGender.Plural; case = GramCase.Nom }
            "го", "ого", "его" -> { gender = GramGender.Masculine; case = GramCase.Gen }
            "му", "ому", "ему" -> { gender = GramGender.Masculine; case = GramCase.Dat }
            "м", "ом", "ем" -> { gender = GramGender.Masculine; case = GramCase.Prep }
            "ым", "им" -> { gender = GramGender.Masculine; case = GramCase.Ins }
            "х", "ых", "их" -> { gender = GramGender.Plural; case = GramCase.Gen }
            "ю", "ую" -> { gender = GramGender.Feminine; case = GramCase.Acc }
            else -> return@replace match.value
        }
        ordinalWords(number, gender, case)
    }

// ---------- Проценты, дроби, целые числа ----------

private fun convertPercents(input: String): String =
    Regex("(?<![\\p{L}\\p{N}])(\\d+(?:[.,]\\d+)?)\\s*%").replace(input) { match ->
        val raw = match.groupValues[1]
        val decimal = raw.split(',', '.')
        if (decimal.size == 2) {
            val integer = decimal[0].toLongOrNull() ?: return@replace match.value
            "${decimalWords(integer, decimal[1])} процента"
        } else {
            val value = raw.toLongOrNull() ?: return@replace match.value
            val word = russianPlural(value, "процент", "процента", "процентов")
            "${cardinalWords(value)} $word"
        }
    }

private fun convertDecimals(input: String): String =
    Regex("(?<![\\p{L}\\p{N}])(\\d+)[.,](\\d+)(?![\\p{L}\\p{N}])").replace(input) { match ->
        val integer = match.groupValues[1].toLongOrNull() ?: return@replace match.value
        decimalWords(integer, match.groupValues[2])
    }

private fun decimalWords(integer: Long, fraction: String): String {
    if (fraction.length > 3) {
        return "${cardinalWords(integer)} запятая ${digitWords(fraction)}"
    }
    val numerator = fraction.toIntOrNull() ?: 0
    val integerWords = cardinalWords(integer, GramGender.Feminine)
    val whole = if (isSingularEnding(integer)) "целая" else "целых"
    val fractionWords = cardinalWords(numerator.toLong(), GramGender.Feminine)
    val singular = isSingularEnding(numerator.toLong())
    val denominator = when (fraction.length) {
        1 -> if (singular) "десятая" else "десятых"
        2 -> if (singular) "сотая" else "сотых"
        3 -> if (singular) "тысячная" else "тысячных"
        else -> ""
    }
    return "$integerWords $whole $fractionWords $denominator".trim()
}

private fun isSingularEnding(n: Long): Boolean {
    val mod100 = (n % 100).toInt()
    return n % 10L == 1L && mod100 != 11
}

private fun digitWords(raw: String): String = raw.mapNotNull { ch ->
    when (ch) {
        '0' -> "ноль"
        '1' -> "один"
        '2' -> "два"
        '3' -> "три"
        '4' -> "четыре"
        '5' -> "пять"
        '6' -> "шесть"
        '7' -> "семь"
        '8' -> "восемь"
        '9' -> "девять"
        else -> null
    }
}.joinToString(" ")

private fun convertIntegers(input: String): String =
    Regex("(?<![\\p{L}\\p{N}])(\\d+)(?![\\p{L}\\p{N}])").replace(input) { match ->
        val raw = match.groupValues[1]
        if (raw.length > 1 && raw.startsWith('0')) return@replace digitWords(raw)
        val value = raw.toLongOrNull()
        if (value == null || raw.length > 12) return@replace digitWords(raw)
        val lastDigit = (value % 10).toInt()
        val after = input.substring(match.range.last + 1)
        val nextWord = Regex("^\\s*([\\p{L}]+)").find(after)?.groupValues?.getOrNull(1).orEmpty()
        val gender = guessNumberGender(nextWord, lastDigit)
        cardinalWords(value, gender)
    }

// ---------- Латиница и греческий ----------

private fun translateForeignScripts(input: String): String {
    var text = Regex("[A-Za-zÀ-ÖØ-öø-ÿĀ-ſ]+(?:['’][A-Za-zÀ-ÖØ-öø-ÿĀ-ſ]+)*").replace(input) { match ->
        transliterateLatinWord(match.value)
    }
    text = Regex("[\\u0370-\\u03FF]+").replace(text) { match ->
        transliterateGreek(match.value)
    }
    return text
}

private fun likelyFrench(word: String): Boolean {
    val w = word.lowercase(Locale.ROOT)
    if (w.any { it in "àâäçéèêëîïôöùûüÿœ" }) return true
    return w.endsWith("ez") || w.endsWith("ille") || w.endsWith("eau") ||
        w.endsWith("eaux") || w.endsWith("eux") || w.endsWith("aux") ||
        w.endsWith("euse") || w.endsWith("oir") || w.endsWith("oire") ||
        w.endsWith("ais") || w.endsWith("ait") || w.endsWith("aient") ||
        w.endsWith("eur") || w.endsWith("eux")
}

private fun stripLatinAccents(raw: String): String {
    val out = StringBuilder(raw.length)
    for (ch in raw.lowercase(Locale.ROOT)) {
        when (ch) {
            'à', 'á', 'â', 'ä', 'ã', 'å' -> out.append('a')
            'ç' -> out.append('c')
            'è', 'é', 'ê', 'ë' -> out.append('e')
            'ì', 'í', 'î', 'ï' -> out.append('i')
            'ñ' -> out.append("n")
            'ò', 'ó', 'ô', 'ö', 'õ' -> out.append('o')
            'ù', 'ú', 'û', 'ü' -> out.append('u')
            'ý', 'ÿ' -> out.append('i')
            'ß' -> out.append("ss")
            'œ', 'æ' -> out.append("e")
            else -> out.append(ch)
        }
    }
    return out.toString()
}

private fun transliterateLatinWord(raw: String): String {
    val lower = stripLatinAccents(raw)
    if (lower.isEmpty()) return ""
    if (lower.contains('\'') || lower.contains('’')) {
        return lower.split('\'', '’').joinToString("") { transliterateLatinWord(it) }
    }
    val french = likelyFrench(raw)
    return transliterateLatinCore(lower, french)
}

private fun transliterateLatinCore(word: String, french: Boolean): String {
    var w = word
    if (french && w.length > 2) {
        when {
            w.endsWith("eaux") -> return transliterateLatinCore(w.dropLast(4), french) + "о"
            w.endsWith("aux") -> return transliterateLatinCore(w.dropLast(3), french) + "о"
            w.endsWith("eau") -> return transliterateLatinCore(w.dropLast(3), french) + "о"
            w.endsWith("eux") -> return transliterateLatinCore(w.dropLast(3), french) + "ё"
            w.endsWith("ez") -> return transliterateLatinCore(w.dropLast(2), french) + "е"
            w.endsWith("ille") && w.length > 4 ->
                return transliterateLatinCore(w.dropLast(4), french) + "ий"
        }
    }
    if (french && w.length > 2 && w.endsWith("e")) w = w.dropLast(1)

    val out = StringBuilder(w.length)
    fun isVowel(c: Char?): Boolean = c != null && c in "aeiouyàâäéèêëîïôöùûü"
    var i = 0
    while (i < w.length) {
        val rest = w.substring(i)
        val next: Char? = w.getOrNull(i + 1)
        when {
            rest.startsWith("sch") -> { out.append("ш"); i += 3; continue }
            rest.startsWith("tch") -> { out.append("ч"); i += 3; continue }
            rest.startsWith("sh") -> { out.append("ш"); i += 2; continue }
            rest.startsWith("ch") -> { out.append(if (french) "ш" else "ч"); i += 2; continue }
            rest.startsWith("ph") -> { out.append("ф"); i += 2; continue }
            rest.startsWith("th") -> { out.append("т"); i += 2; continue }
            rest.startsWith("ck") -> { out.append("к"); i += 2; continue }
            rest.startsWith("qu") -> { out.append(if (french) "к" else "кв"); i += 2; continue }
            rest.startsWith("gn") && french -> { out.append("нь"); i += 2; continue }
            rest.startsWith("oi") -> { out.append("уа"); i += 2; continue }
            rest.startsWith("oy") -> { out.append("уай"); i += 2; continue }
            rest.startsWith("au") -> { out.append("о"); i += 2; continue }
            rest.startsWith("ou") -> { out.append("у"); i += 2; continue }
            rest.startsWith("eu") -> { out.append(if (french) "ё" else "э"); i += 2; continue }
            rest.startsWith("ai") -> { out.append(if (french) "э" else "ей"); i += 2; continue }
            rest.startsWith("ei") -> { out.append("ей"); i += 2; continue }
            rest.startsWith("oo") -> { out.append("у"); i += 2; continue }
            rest.startsWith("ee") -> { out.append("и"); i += 2; continue }
            rest.startsWith("ea") -> { out.append("и"); i += 2; continue }
            rest.startsWith("ng") -> { out.append("нг"); i += 2; continue }
            rest.startsWith("wr") -> { out.append("р"); i += 2; continue }
            rest.startsWith("kn") -> { out.append("н"); i += 2; continue }
        }
        val c = w[i]
        val prev: Char? = if (i > 0) w[i - 1] else null
        when (c) {
            'a' -> out.append("а")
            'b' -> out.append("б")
            'c' -> out.append(if (next in setOf('e', 'i', 'y')) "с" else "к")
            'd' -> out.append("д")
            'e' -> out.append("е")
            'f' -> out.append("ф")
            'g' -> out.append(if (next in setOf('e', 'i', 'y')) "ж" else "г")
            'h' -> out.append("х")
            'i' -> out.append("и")
            'j' -> out.append("ж")
            'k' -> out.append("к")
            'l' -> out.append("л")
            'm' -> out.append("м")
            'n' -> out.append("н")
            'o' -> out.append("о")
            'p' -> out.append("п")
            'q' -> out.append("к")
            'r' -> out.append("р")
            's' -> out.append(if (isVowel(prev) && isVowel(next)) "з" else "с")
            't' -> out.append("т")
            'u' -> out.append("у")
            'v' -> out.append("в")
            'w' -> out.append("в")
            'x' -> out.append("кс")
            'y' -> out.append("и")
            'z' -> out.append("з")
            else -> if (c.isLetter()) out.append("") else out.append("")
        }
        i++
    }
    return out.toString()
}

private fun transliterateGreek(raw: String): String {
    val out = StringBuilder()
    for (ch in raw.lowercase(Locale.ROOT)) {
        when (ch) {
            'α' -> out.append("а")
            'β' -> out.append("в")
            'γ' -> out.append("г")
            'δ' -> out.append("д")
            'ε' -> out.append("е")
            'ζ' -> out.append("з")
            'η' -> out.append("и")
            'θ' -> out.append("ф")
            'ι' -> out.append("и")
            'κ' -> out.append("к")
            'λ' -> out.append("л")
            'μ' -> out.append("м")
            'ν' -> out.append("н")
            'ξ' -> out.append("кс")
            'ο' -> out.append("о")
            'π' -> out.append("п")
            'ρ' -> out.append("р")
            'σ', 'ς' -> out.append("с")
            'τ' -> out.append("т")
            'υ' -> out.append("и")
            'φ' -> out.append("ф")
            'χ' -> out.append("х")
            'ψ' -> out.append("пс")
            'ω' -> out.append("о")
            else -> out.append(' ')
        }
    }
    return out.toString()
}

// ---------- Очистка ----------

private fun cleanupSpeechText(input: String): String {
    var text = input
    text = text.replace("\u00AD", "").replace("\u200B", "").replace("\uFEFF", "")
    text = Regex("[\\s\\u00A0\\u2007\\u202F]+").replace(text, " ")
    text = Regex(" +([,.;:!?])").replace(text, "$1")
    text = text.replace("( ", "(").replace(" )", ")")
    return text.trim()
}

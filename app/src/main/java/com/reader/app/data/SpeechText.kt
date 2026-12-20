package com.reader.app.data

import java.util.Locale

/** Версия подготовки текста для Silero API: меняет ключ кэша синтеза. */
const val SPEECH_TEXT_VERSION = 5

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
fun prepareSpeechText(text: String, pronunciation: String = ""): String =
    prepareSpeechTextInternal(
        text = text,
        pronunciation = pronunciation,
        transliterateForeign = true,
        stripStress = false,
    )

/**
 * Подготовка текста для системного Android TTS: те же числительные, даты,
 * сокращения и символы, но без транслитерации латиницы и без разметки ударений
 * Silero (системный движок читает кириллицу и латиницу сам).
 */
fun prepareSystemSpeechText(text: String, pronunciation: String = ""): String =
    prepareSpeechTextInternal(
        text = text,
        pronunciation = pronunciation,
        transliterateForeign = false,
        stripStress = true,
    )

private fun prepareSpeechTextInternal(
    text: String,
    pronunciation: String,
    transliterateForeign: Boolean,
    stripStress: Boolean,
): String {
    if (text.isBlank()) return ""
    var value = normalizeSpeechSpaces(text)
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
    value = expandArabicOrdinals(value)
    value = convertIntegers(value)
    if (transliterateForeign) value = translateForeignScripts(value)
    value = cleanupSpeechText(value)
    if (stripStress) value = stripSpeechStressMarks(value)
    return value.trim()
}

/** Приводит неразрывные и узкие пробелы к обычным до разбора чисел и сокращений. */
private fun normalizeSpeechSpaces(text: String): String =
    text.replace('\u00A0', ' ').replace('\u2007', ' ').replace('\u202F', ' ')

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

private fun cardinalWords(n: Long, gender: GramGender = GramGender.Masculine): String =
    cardinalWordsCase(n, gender, GramCase.Nom, animate = false)

// Полные склонения количественных числительных по падежам.
// Порядок в списках совпадает с порядком объявления GramCase: Nom, Gen, Dat, Acc, Ins, Prep.
private fun caseForms(
    nom: String,
    gen: String,
    dat: String,
    ins: String,
    prep: String,
    acc: String = nom,
): List<String> = listOf(nom, gen, dat, acc, ins, prep)

private fun formForCase(forms: List<String>, case: GramCase): String = forms[case.ordinal]

private val CARDINAL_HUNDREDS_CASE: List<List<String>> = listOf(
    emptyList(),
    caseForms("сто", "ста", "ста", "ста", "ста"),
    caseForms("двести", "двухсот", "двумстам", "двумястами", "двухстах"),
    caseForms("триста", "трёхсот", "трёмстам", "тремястами", "трёхстах"),
    caseForms("четыреста", "четырёхсот", "четырёмстам", "четырьмястами", "четырёхстах"),
    caseForms("пятьсот", "пятисот", "пятистам", "пятьюстами", "пятистах"),
    caseForms("шестьсот", "шестисот", "шестистам", "шестьюстами", "шестистах"),
    caseForms("семьсот", "семисот", "семистам", "семьюстами", "семистах"),
    caseForms("восемьсот", "восьмисот", "восьмистам", "восемьюстами", "восьмистах"),
    caseForms("девятьсот", "девятисот", "девятистам", "девятьюстами", "девятистах"),
)

private val CARDINAL_TENS_CASE: Map<Int, List<String>> = mapOf(
    2 to caseForms("двадцать", "двадцати", "двадцати", "двадцатью", "двадцати"),
    3 to caseForms("тридцать", "тридцати", "тридцати", "тридцатью", "тридцати"),
    4 to caseForms("сорок", "сорока", "сорока", "сорока", "сорока"),
    5 to caseForms("пятьдесят", "пятидесяти", "пятидесяти", "пятьюдесятью", "пятидесяти"),
    6 to caseForms("шестьдесят", "шестидесяти", "шестидесяти", "шестьюдесятью", "шестидесяти"),
    7 to caseForms("семьдесят", "семидесяти", "семидесяти", "семьюдесятью", "семидесяти"),
    8 to caseForms("восемьдесят", "восьмидесяти", "восьмидесяти", "восемьюдесятью", "восьмидесяти"),
    9 to caseForms("девяносто", "девяноста", "девяноста", "девяноста", "девяноста"),
)

private val CARDINAL_UNIT_CASE: Map<Int, List<String>> = mapOf(
    5 to caseForms("пять", "пяти", "пяти", "пятью", "пяти"),
    6 to caseForms("шесть", "шести", "шести", "шестью", "шести"),
    7 to caseForms("семь", "семи", "семи", "семью", "семи"),
    8 to caseForms("восемь", "восьми", "восьми", "восемью", "восьми"),
    9 to caseForms("девять", "девяти", "девяти", "девятью", "девяти"),
)

private fun teenCaseWord(value: Int, case: GramCase): String {
    val nom = CARDINAL_TEENS[value - 10]
    return when (case) {
        GramCase.Nom, GramCase.Acc -> nom
        GramCase.Gen, GramCase.Dat, GramCase.Prep -> nom.dropLast(1) + "и"
        GramCase.Ins -> nom.dropLast(1) + "ью"
    }
}

private fun cardinalUnitCase(
    digit: Int,
    gender: GramGender,
    case: GramCase,
    animate: Boolean,
): String {
    if (digit == 1) {
        return when (gender) {
            GramGender.Masculine -> when (case) {
                GramCase.Nom -> "один"
                GramCase.Gen -> "одного"
                GramCase.Dat -> "одному"
                GramCase.Acc -> if (animate) "одного" else "один"
                GramCase.Ins -> "одним"
                GramCase.Prep -> "одном"
            }
            GramGender.Feminine -> when (case) {
                GramCase.Nom -> "одна"
                GramCase.Gen, GramCase.Dat, GramCase.Ins, GramCase.Prep -> "одной"
                GramCase.Acc -> "одну"
            }
            GramGender.Neuter -> when (case) {
                GramCase.Nom -> "одно"
                GramCase.Gen -> "одного"
                GramCase.Dat -> "одному"
                GramCase.Acc -> if (animate) "одного" else "одно"
                GramCase.Ins -> "одним"
                GramCase.Prep -> "одном"
            }
            GramGender.Plural -> when (case) {
                GramCase.Nom -> "одни"
                GramCase.Gen -> "одних"
                GramCase.Dat -> "одним"
                GramCase.Acc -> if (animate) "одних" else "одни"
                GramCase.Ins -> "одними"
                GramCase.Prep -> "одних"
            }
        }
    }
    if (digit == 2) {
        val feminine = gender == GramGender.Feminine
        return when (case) {
            GramCase.Nom -> if (feminine) "две" else "два"
            GramCase.Gen -> "двух"
            GramCase.Dat -> "двум"
            GramCase.Acc -> when {
                animate -> "двух"
                feminine -> "две"
                else -> "два"
            }
            GramCase.Ins -> "двумя"
            GramCase.Prep -> "двух"
        }
    }
    if (digit == 3) {
        return when (case) {
            GramCase.Nom -> "три"
            GramCase.Gen -> "трёх"
            GramCase.Dat -> "трём"
            GramCase.Acc -> if (animate) "трёх" else "три"
            GramCase.Ins -> "тремя"
            GramCase.Prep -> "трёх"
        }
    }
    if (digit == 4) {
        return when (case) {
            GramCase.Nom -> "четыре"
            GramCase.Gen -> "четырёх"
            GramCase.Dat -> "четырём"
            GramCase.Acc -> if (animate) "четырёх" else "четыре"
            GramCase.Ins -> "четырьмя"
            GramCase.Prep -> "четырёх"
        }
    }
    return formForCase(CARDINAL_UNIT_CASE.getValue(digit), case)
}

private fun cardinalUnder1000Case(
    n: Int,
    gender: GramGender,
    case: GramCase,
    animate: Boolean,
): String {
    if (n == 0) return ""
    val parts = mutableListOf<String>()
    val hundreds = n / 100
    if (hundreds > 0) {
        parts += formForCase(CARDINAL_HUNDREDS_CASE[hundreds], case)
    }
    val rest = n % 100
    when {
        rest == 0 -> Unit
        rest < 10 -> parts += cardinalUnitCase(rest, gender, case, animate)
        rest < 20 -> parts += teenCaseWord(rest, case)
        else -> {
            val tens = rest / 10
            val units = rest % 10
            parts += formForCase(CARDINAL_TENS_CASE.getValue(tens), case)
            if (units > 0) {
                parts += cardinalUnitCase(units, gender, case, animate)
            }
        }
    }
    return parts.joinToString(" ")
}

private data class ScaleForms(
    val one: String,
    val few: String,
    val many: String,
    val singular: List<String>,
    val plural: List<String>,
    val feminine: Boolean,
)

private val SCALE_FORMS: Map<Long, ScaleForms> = mapOf(
    1_000L to ScaleForms(
        one = "тысяча",
        few = "тысячи",
        many = "тысяч",
        singular = listOf("тысяча", "тысячи", "тысяче", "тысячу", "тысячей", "тысяче"),
        plural = listOf("тысячи", "тысяч", "тысячам", "тысячи", "тысячами", "тысячах"),
        feminine = true,
    ),
    1_000_000L to ScaleForms(
        one = "миллион",
        few = "миллиона",
        many = "миллионов",
        singular = listOf("миллион", "миллиона", "миллиону", "миллион", "миллионом", "миллионе"),
        plural = listOf("миллионы", "миллионов", "миллионам", "миллионы", "миллионами", "миллионах"),
        feminine = false,
    ),
    1_000_000_000L to ScaleForms(
        one = "миллиард",
        few = "миллиарда",
        many = "миллиардов",
        singular = listOf("миллиард", "миллиарда", "миллиарду", "миллиард", "миллиардом", "миллиарде"),
        plural = listOf("миллиарды", "миллиардов", "миллиардам", "миллиарды", "миллиардами", "миллиардах"),
        feminine = false,
    ),
)

private fun scaledGroupWords(group: Long, scale: Long, case: GramCase): String {
    val info = SCALE_FORMS.getValue(scale)
    val groupGender = if (info.feminine) GramGender.Feminine else GramGender.Masculine
    val omitOne = info.feminine && group == 1L
    val groupWords = if (omitOne) {
        ""
    } else {
        cardinalUnder1000Case(group.toInt(), groupGender, case, animate = false)
    }
    val noun = if (case == GramCase.Nom || case == GramCase.Acc) {
        val form = russianPlural(group, info.one, info.few, info.many)
        when (form) {
            info.one -> if (info.feminine && case == GramCase.Acc) {
                info.singular[GramCase.Acc.ordinal]
            } else {
                info.singular[GramCase.Nom.ordinal]
            }
            info.few -> info.singular[GramCase.Gen.ordinal]
            else -> info.plural[GramCase.Gen.ordinal]
        }
    } else {
        val singular = russianPlural(group, info.one, info.few, info.many) == info.one
        if (singular) info.singular[case.ordinal] else info.plural[case.ordinal]
    }
    return if (groupWords.isEmpty()) noun else "$groupWords $noun"
}

private fun cardinalWordsCase(
    n: Long,
    gender: GramGender,
    case: GramCase,
    animate: Boolean,
): String {
    if (n == 0L) {
        return when (case) {
            GramCase.Nom, GramCase.Acc -> "ноль"
            GramCase.Gen -> "нуля"
            GramCase.Dat -> "нулю"
            GramCase.Ins -> "нулём"
            GramCase.Prep -> "нуле"
        }
    }
    val parts = mutableListOf<String>()
    var rest = n
    val billions = rest / 1_000_000_000L
    if (billions > 0) {
        parts += scaledGroupWords(billions, 1_000_000_000L, case)
        rest %= 1_000_000_000L
    }
    val millions = rest / 1_000_000L
    if (millions > 0) {
        parts += scaledGroupWords(millions, 1_000_000L, case)
        rest %= 1_000_000L
    }
    val thousands = rest / 1_000L
    if (thousands > 0) {
        parts += scaledGroupWords(thousands, 1_000L, case)
        rest %= 1_000L
    }
    if (rest > 0) {
        parts += cardinalUnder1000Case(rest.toInt(), gender, case, animate)
    }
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

private fun isMasculineException(word: String): Boolean =
    word in MASCULINE_EXCEPTIONS ||
        (word.isNotEmpty() && MASCULINE_EXCEPTIONS.any {
            it.length == word.length && it.dropLast(1) == word.dropLast(1)
        })

private fun keywordNounGender(word: String): GramGender? {
    val forms = KEYWORD_FORMS[word.lowercase(Locale.ROOT)] ?: return null
    return forms.firstOrNull { it.gender != GramGender.Plural }?.gender
}

private fun guessNumberGender(
    nextWords: List<String>,
    lastDigit: Int,
    case: GramCase,
): GramGender {
    if (lastDigit != 1 && lastDigit != 2) return GramGender.Masculine
    val first = nextWords.firstOrNull().orEmpty()
    val last = nextWords.lastOrNull().orEmpty()
    if (first.isEmpty()) return GramGender.Masculine
    if (lastDigit == 1) {
        keywordNounGender(last)?.let { return it }
        keywordNounGender(first)?.let { return it }
    }

    if (case == GramCase.Gen || case == GramCase.Dat || case == GramCase.Ins || case == GramCase.Prep) {
        if (lastDigit != 1) return GramGender.Masculine
        // В косвенных падежах у «один» различаются только женский и не-женский род.
        val candidates = if (nextWords.size > 1) listOf(first, last) else listOf(first)
        for (word in candidates) {
            when (case) {
                GramCase.Gen -> when {
                    word.endsWith("ой") || word.endsWith("ей") -> return GramGender.Feminine
                    word.endsWith("ы") || word.endsWith("и") -> return GramGender.Feminine
                    word.endsWith("а") || word.endsWith("я") -> return GramGender.Masculine
                }
                GramCase.Dat -> when {
                    word.endsWith("ой") || word.endsWith("ей") -> return GramGender.Feminine
                    word.endsWith("е") || word.endsWith("и") -> return GramGender.Feminine
                    word.endsWith("у") || word.endsWith("ю") -> return GramGender.Masculine
                }
                GramCase.Ins -> when {
                    word.endsWith("ой") || word.endsWith("ей") || word.endsWith("ою") ||
                        word.endsWith("ею") || word.endsWith("ёй") || word.endsWith("ью") ->
                        return GramGender.Feminine
                    word.endsWith("ом") || word.endsWith("ем") || word.endsWith("ём") ||
                        word.endsWith("ым") || word.endsWith("им") -> return GramGender.Masculine
                }
                GramCase.Prep -> when {
                    word.endsWith("ой") || word.endsWith("ей") -> return GramGender.Feminine
                    word.endsWith("ом") || word.endsWith("ем") || word.endsWith("ём") ->
                        return GramGender.Masculine
                    // «одной книге» / «одном доме»: у существительного формы на -е совпадают.
                    word.endsWith("и") && !word.endsWith("ии") -> return GramGender.Feminine
                }
                else -> Unit
            }
        }
        return GramGender.Masculine
    }

    if (case == GramCase.Acc) {
        val word = last
        return when {
            word.endsWith("ую") || word.endsWith("юю") || word.endsWith("у") || word.endsWith("ю") ->
                GramGender.Feminine
            word.endsWith("ого") || word.endsWith("его") ||
                word.endsWith("ый") || word.endsWith("ий") || word.endsWith("ой") ->
                GramGender.Masculine
            word.endsWith("ое") || word.endsWith("ее") || word.endsWith("о") ||
                word.endsWith("е") || word.endsWith("ё") || word.endsWith("мя") ->
                GramGender.Neuter
            word.endsWith("а") || word.endsWith("я") -> GramGender.Masculine
            else -> GramGender.Masculine
        }
    }

    // Именительный (и совпадающий с ним винительный) падеж.
    if (lastDigit == 2) {
        val word = last
        if (isMasculineException(word)) return GramGender.Masculine
        if (word.endsWith("мени")) return GramGender.Neuter
        return when {
            word.endsWith("ые") || word.endsWith("ие") -> GramGender.Feminine
            word.endsWith("ых") || word.endsWith("их") -> GramGender.Masculine
            word.endsWith("ы") || word.endsWith("и") -> GramGender.Feminine
            else -> GramGender.Masculine
        }
    }

    val word = last
    if (isMasculineException(word)) return GramGender.Masculine
    return when {
        word.endsWith("мя") -> GramGender.Neuter
        word.endsWith("ая") || word.endsWith("яя") || word.endsWith("ую") || word.endsWith("юю") ->
            GramGender.Feminine
        word.endsWith("ое") || word.endsWith("ее") -> GramGender.Neuter
        word.endsWith("ый") || word.endsWith("ий") || word.endsWith("ой") -> GramGender.Masculine
        word.endsWith("ого") || word.endsWith("его") ||
            word.endsWith("ому") || word.endsWith("ему") -> GramGender.Masculine
        word.endsWith("ость") || word.endsWith("есть") || word.endsWith("знь") ||
            word.endsWith("чь") || word.endsWith("шь") || word.endsWith("жь") ||
            word.endsWith("щь") -> GramGender.Feminine
        word.endsWith("тель") || word.endsWith("арь") || word.endsWith("ень") ||
            word.endsWith("онь") || word.endsWith("ырь") || word.endsWith("й") ->
            GramGender.Masculine
        word.endsWith("ь") -> GramGender.Feminine
        word.endsWith("ы") || word.endsWith("и") -> GramGender.Plural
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
        val prev = previousWordBefore(input, match.range.first)
        val dayGender: GramGender
        val dayCase: GramCase
        when {
            prev == "к" || prev == "ко" -> {
                dayGender = GramGender.Masculine
                dayCase = GramCase.Dat
            }
            prev in PREPOSITIONAL_GOVERNORS -> {
                dayGender = GramGender.Masculine
                dayCase = GramCase.Prep
            }
            prev == "на" || prev == "в" || prev == "во" -> {
                dayGender = GramGender.Neuter
                dayCase = GramCase.Acc
            }
            else -> {
                dayGender = GramGender.Masculine
                dayCase = GramCase.Gen
            }
        }
        val dayText = ordinalWords(day, dayGender, dayCase)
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

private data class KeywordForm(val gender: GramGender, val case: GramCase)

private val KEYWORD_FORMS: Map<String, List<KeywordForm>> by lazy { buildKeywordForms() }

private fun buildKeywordForms(): Map<String, List<KeywordForm>> {
    val out = linkedMapOf<String, MutableList<KeywordForm>>()

    fun add(form: String, gender: GramGender, case: GramCase) {
        val key = form.lowercase(Locale.ROOT)
        val list = out.getOrPut(key) { mutableListOf() }
        val item = KeywordForm(gender, case)
        if (item !in list) list += item
    }

    fun plural(form: String, case: GramCase) = add(form, GramGender.Plural, case)

    fun addMasculineHard(base: String, pluralNom: String) {
        add(base, GramGender.Masculine, GramCase.Nom)
        add(base, GramGender.Masculine, GramCase.Acc)
        add(base + "а", GramGender.Masculine, GramCase.Gen)
        add(base + "у", GramGender.Masculine, GramCase.Dat)
        add(base + "ом", GramGender.Masculine, GramCase.Ins)
        add(base + "е", GramGender.Masculine, GramCase.Prep)
        plural(pluralNom, GramCase.Nom)
        plural(pluralNom, GramCase.Acc)
        plural(base + "ов", GramCase.Gen)
        plural(base + "ам", GramCase.Dat)
        plural(base + "ами", GramCase.Ins)
        plural(base + "ах", GramCase.Prep)
    }

    fun addFeminineA(
        nom: String,
        genSg: String,
        datPrepSg: String,
        accSg: String,
        insSg: String,
        genPl: String,
        datPl: String,
        insPl: String,
        prepPl: String,
    ) {
        add(nom, GramGender.Feminine, GramCase.Nom)
        add(genSg, GramGender.Feminine, GramCase.Gen)
        add(datPrepSg, GramGender.Feminine, GramCase.Dat)
        add(accSg, GramGender.Feminine, GramCase.Acc)
        add(insSg, GramGender.Feminine, GramCase.Ins)
        add(datPrepSg, GramGender.Feminine, GramCase.Prep)
        plural(genSg, GramCase.Nom)
        plural(genSg, GramCase.Acc)
        plural(genPl, GramCase.Gen)
        plural(datPl, GramCase.Dat)
        plural(insPl, GramCase.Ins)
        plural(prepPl, GramCase.Prep)
    }

    // Год: «1869 года» — по умолчанию родительный, «в году» — предложный, «к году» — дательный.
    add("год", GramGender.Masculine, GramCase.Nom)
    add("год", GramGender.Masculine, GramCase.Acc)
    add("года", GramGender.Masculine, GramCase.Gen)
    add("годы", GramGender.Plural, GramCase.Nom)
    add("годы", GramGender.Plural, GramCase.Acc)
    add("году", GramGender.Masculine, GramCase.Prep)
    add("году", GramGender.Masculine, GramCase.Dat)
    add("годом", GramGender.Masculine, GramCase.Ins)
    add("годе", GramGender.Masculine, GramCase.Prep)
    add("года", GramGender.Plural, GramCase.Nom)
    add("года", GramGender.Plural, GramCase.Acc)
    add("годов", GramGender.Plural, GramCase.Gen)
    add("годам", GramGender.Plural, GramCase.Dat)
    add("годами", GramGender.Plural, GramCase.Ins)
    add("годах", GramGender.Plural, GramCase.Prep)

    // Век.
    addMasculineHard("век", "века")
    add("веку", GramGender.Masculine, GramCase.Prep)
    add("веки", GramGender.Plural, GramCase.Nom)
    add("веки", GramGender.Plural, GramCase.Acc)

    // Том (в том числе разговорное «тома» во множественном числе).
    addMasculineHard("том", "томы")
    add("тома", GramGender.Plural, GramCase.Nom)
    add("тома", GramGender.Plural, GramCase.Acc)

    addMasculineHard("отдел", "отделы")
    addMasculineHard("раздел", "разделы")

    addFeminineA(
        "глава", "главы", "главе", "главу", "главой",
        "глав", "главам", "главами", "главах",
    )
    addFeminineA(
        "книга", "книги", "книге", "книгу", "книгой",
        "книг", "книгам", "книгами", "книгах",
    )
    addFeminineA(
        "сцена", "сцены", "сцене", "сцену", "сценой",
        "сцен", "сценам", "сценами", "сценах",
    )
    addFeminineA(
        "часть", "части", "части", "часть", "частью",
        "частей", "частям", "частями", "частях",
    )
    addFeminineA(
        "песнь", "песни", "песни", "песнь", "песнью",
        "песен", "песням", "песнями", "песнях",
    )
    add("песней", GramGender.Feminine, GramCase.Ins)
    plural("песней", GramCase.Gen)

    fun addNeuterIE(base: String) {
        val stem = base.dropLast(2) // «действ» из «действие»
        val gen = stem + "ия"
        val dat = stem + "ию"
        val ins = stem + "ием"
        val prep = stem + "ии"
        val genPl = stem + "ий"
        val datPl = stem + "иям"
        val insPl = stem + "иями"
        val prepPl = stem + "иях"
        add(base, GramGender.Neuter, GramCase.Nom)
        add(base, GramGender.Neuter, GramCase.Acc)
        add(gen, GramGender.Neuter, GramCase.Gen)
        add(dat, GramGender.Neuter, GramCase.Dat)
        add(ins, GramGender.Neuter, GramCase.Ins)
        add(prep, GramGender.Neuter, GramCase.Prep)
        plural(gen, GramCase.Nom)
        plural(gen, GramCase.Acc)
        plural(genPl, GramCase.Gen)
        plural(datPl, GramCase.Dat)
        plural(insPl, GramCase.Ins)
        plural(prepPl, GramCase.Prep)
    }
    addNeuterIE("действие")
    addNeuterIE("столетие")
    addNeuterIE("тысячелетие")

    return out
}

private fun grammarForKeyword(
    keyword: String,
    input: String,
    startIndex: Int,
): Pair<GramGender, GramCase> {
    val w = keyword.lowercase(Locale.ROOT)
    val allowed = casesForPreviousWord(previousWordBefore(input, startIndex))
    val candidates = KEYWORD_FORMS[w]
    if (!candidates.isNullOrEmpty()) {
        val filtered = if (allowed == null) {
            candidates
        } else {
            candidates.filter { it.case in allowed }.ifEmpty { candidates }
        }
        val chosen = filtered.first()
        return chosen.gender to chosen.case
    }
    // Резерв для нестандартных форм: род по основе и родительный/предложный по умолчанию.
    val gender = when {
        w.startsWith("глав") || w.startsWith("част") || w.startsWith("книг") ||
            w.startsWith("песн") || w.startsWith("сцен") -> GramGender.Feminine
        w.startsWith("действ") || w.startsWith("столет") -> GramGender.Neuter
        else -> GramGender.Masculine
    }
    val nounCase = when {
        w.endsWith("ах") || w.endsWith("ях") -> GramCase.Prep
        w.endsWith("ов") || w.endsWith("ей") || w.endsWith("ы") || w.endsWith("и") -> GramCase.Gen
        w.endsWith("ам") || w.endsWith("ям") -> GramCase.Dat
        w.endsWith("ом") || w.endsWith("ем") -> GramCase.Ins
        w.endsWith("у") || w.endsWith("ю") -> GramCase.Dat
        else -> GramCase.Nom
    }
    val plural = w.endsWith("ы") || w.endsWith("и") || w.endsWith("ах") || w.endsWith("ях") ||
        w.endsWith("ам") || w.endsWith("ям") || w.endsWith("ами") || w.endsWith("ями")
    return (if (plural) GramGender.Plural else gender) to nounCase
}

// ---------- Согласование числительных с контекстом ----------

private const val WORD_PATTERN = "[\\p{L}]+(?:-[\\p{L}]+)*"

private val GENITIVE_GOVERNORS = setOf(
    "у", "от", "ото", "до", "без", "безо", "для", "из", "изо", "около", "после",
    "вокруг", "кроме", "возле", "против", "ради", "среди", "мимо", "напротив",
    "вместо", "свыше", "вдоль", "вне", "позади", "впереди", "из-за", "из-под",
    "порядка", "более", "менее", "больше", "меньше", "старше", "младше",
    "выше", "ниже", "дороже", "дешевле", "быстрее", "медленнее", "нет",
)

private val DATIVE_GOVERNORS = setOf(
    "к", "ко", "благодаря", "согласно", "вопреки", "навстречу", "подобно", "наперекор",
)

private val INSTRUMENTAL_GOVERNORS = setOf(
    "над", "надо", "перед", "передо", "между", "меж", "рядом", "вместе", "вслед",
)

private val PREPOSITIONAL_GOVERNORS = setOf("о", "об", "обо", "при")

private val ACCUSATIVE_GOVERNORS = setOf(
    "через", "про", "сквозь", "спустя", "включая", "исключая",
)

private val FUNCTION_WORDS = setOf(
    "и", "а", "но", "или", "да", "же", "ли", "бы", "не", "ни",
    "что", "чтобы", "как", "когда", "где", "куда", "откуда", "потому",
    "это", "этот", "эта", "это", "эти", "тот", "та", "то", "те",
    "он", "она", "оно", "они", "его", "её", "ее", "их", "ему", "ей", "им",
    "был", "была", "было", "были", "будет", "будут", "есть", "быть",
    "в", "во", "на", "с", "со", "к", "ко", "по", "о", "об", "обо", "от", "до",
    "из", "за", "под", "при", "для", "у", "над", "перед", "между",
)

private fun casesForPreviousWord(word: String): Set<GramCase>? {
    if (word.isEmpty()) return null
    return when {
        word in GENITIVE_GOVERNORS -> setOf(GramCase.Gen)
        word in DATIVE_GOVERNORS -> setOf(GramCase.Dat)
        word in INSTRUMENTAL_GOVERNORS -> setOf(GramCase.Ins)
        word in PREPOSITIONAL_GOVERNORS -> setOf(GramCase.Prep)
        word in ACCUSATIVE_GOVERNORS -> setOf(GramCase.Acc)
        word == "по" -> setOf(GramCase.Dat, GramCase.Acc)
        word == "с" || word == "со" -> setOf(GramCase.Gen, GramCase.Ins)
        word == "за" || word == "под" || word == "подо" -> setOf(GramCase.Acc, GramCase.Ins)
        word == "в" || word == "во" || word == "на" -> setOf(GramCase.Acc, GramCase.Prep)
        else -> null
    }
}

private fun previousWordBefore(input: String, startIndex: Int): String {
    if (startIndex <= 0) return ""
    return Regex(WORD_PATTERN)
        .findAll(input.substring(0, startIndex.coerceAtMost(input.length)))
        .lastOrNull()
        ?.value
        ?.lowercase(Locale.ROOT)
        ?: ""
}

private data class NumberContext(
    val prevWord: String,
    val nextWords: List<String>,
)

private fun extractNumberContext(input: String, start: Int, endExclusive: Int): NumberContext {
    val prev = previousWordBefore(input, start)
    val words = mutableListOf<String>()
    var i = endExclusive.coerceAtMost(input.length)
    while (words.size < 3) {
        var j = i
        while (j < input.length && input[j].isWhitespace()) j++
        if (j == i || j >= input.length) break
        val wordStart = j
        while (j < input.length && (input[j].isLetter() || input[j] == '-')) j++
        if (j == wordStart) break
        val word = input.substring(wordStart, j).lowercase(Locale.ROOT)
        if (word in FUNCTION_WORDS) break
        words += word
        // После знака препинания или конца предложения контекст обрывается.
        if (j < input.length && input[j] !in " \t\r\n") break
        i = j
    }
    return NumberContext(prev, words)
}

private val NOMINATIVE_OM_EM_WORDS = setOf(
    "дом", "том", "гром", "ром", "ком", "сом", "лом", "водоём", "приём",
    "объём", "подъём", "заём", "наём", "крем", "шлем", "терем", "гарем",
)

private val NOMINATIVE_OY_WORDS = setOf(
    "герой", "покой", "слой", "бой", "рой", "строй", "прибой", "конвой",
    "забой", "разбой", "гной", "зной", "сбой", "отбой", "водопой",
    "большой", "другой", "молодой", "плохой", "сухой", "простой",
    "пустой", "святой", "живой", "чужой", "дорогой",
)

private val NOMINATIVE_E_WORDS = setOf("море", "поле", "горе", "солнце", "сердце")

private fun followingCaseHint(words: List<String>): GramCase? {
    for (index in words.indices.reversed()) {
        val word = words[index]
        if (word.isEmpty()) continue
        val isLast = index == words.lastIndex
        when {
            word.endsWith("ами") || word.endsWith("ями") ||
                word.endsWith("ыми") || word.endsWith("ими") -> return GramCase.Ins
            word.endsWith("ах") || word.endsWith("ях") -> return GramCase.Prep
            word.endsWith("ам") || word.endsWith("ям") -> return GramCase.Dat
            word.endsWith("ую") || word.endsWith("юю") -> return GramCase.Acc
            (word.endsWith("ом") || word.endsWith("ём") || word.endsWith("ем")) &&
                word !in NOMINATIVE_OM_EM_WORDS -> return GramCase.Ins
            word.endsWith("ою") || word.endsWith("ею") || word.endsWith("ёй") -> return GramCase.Ins
            word.endsWith("ой") && isLast && word !in NOMINATIVE_OY_WORDS -> return GramCase.Ins
            word.endsWith("е") && word !in NOMINATIVE_E_WORDS -> return GramCase.Prep
        }
    }
    return null
}

private data class NumberAgreement(val case: GramCase, val animate: Boolean)

private fun resolveNumberAgreement(
    prevWord: String,
    nextWords: List<String>,
    number: Long,
): NumberAgreement {
    val allowed = casesForPreviousWord(prevWord)
    val hint = followingCaseHint(nextWords)
    val nextWord = nextWords.firstOrNull().orEmpty()
    val case = when {
        allowed != null && allowed.size == 1 -> allowed.first()
        prevWord == "по" -> {
            when {
                hint == GramCase.Dat -> GramCase.Dat
                number % 10 == 1L && number % 100 != 11L -> GramCase.Dat
                else -> GramCase.Acc
            }
        }
        allowed != null -> {
            val inferred = hint ?: when (prevWord) {
                "с", "со" -> GramCase.Gen
                "за", "под", "подо", "в", "во", "на" -> GramCase.Acc
                else -> null
            }
            if (inferred != null && inferred in allowed) inferred else allowed.first()
        }
        else -> when {
            hint == GramCase.Acc -> GramCase.Acc
            atMostFourUnit(number) in 2..4 &&
                looksAccusativeAnimateGenPlural(nextWords.lastOrNull().orEmpty()) -> GramCase.Acc
            nextWord.endsWith("у") || nextWord.endsWith("ю") -> GramCase.Acc
            else -> GramCase.Nom
        }
    }
    val animate = when {
        case != GramCase.Acc -> false
        atMostFourUnit(number) == 0 -> false
        else -> followingIsAnimateAcc(nextWords, number)
    }
    return NumberAgreement(case, animate)
}

private fun looksAccusativeAnimateGenPlural(word: String): Boolean =
    word.endsWith("ов") || word.endsWith("ев") || word.endsWith("ей") ||
        word.endsWith("ий") || word.endsWith("ек") || word.endsWith("ок") ||
        word.endsWith("ин") || word.endsWith("ёр")

private fun atMostFourUnit(number: Long): Int {
    val mod100 = (number % 100).toInt()
    if (mod100 in 11..14) return 0
    val unit = mod100 % 10
    return if (unit in 1..4) unit else 0
}

private fun followingIsAnimateAcc(words: List<String>, number: Long): Boolean {
    val unit = atMostFourUnit(number)
    if (unit == 0) return false
    val last = words.lastOrNull().orEmpty()
    val first = words.firstOrNull().orEmpty()
    if (unit == 1 && (first.endsWith("ого") || first.endsWith("его"))) return true
    if (unit in 2..4 && (first.endsWith("ых") || first.endsWith("их"))) {
        // У прилагательного форма общая с неодушевлённым; смотрим на существительное в конце.
        if (last.endsWith("ов") || last.endsWith("ев") || last.endsWith("ей") || last.endsWith("ий")) {
            return true
        }
    }
    if (unit == 1) {
        return last.endsWith("а") || last.endsWith("я")
    }
    // 2–4: у одушевлённого винительного существительное стоит в родительном множественного.
    return last.endsWith("ов") || last.endsWith("ев") || last.endsWith("ей") ||
        last.endsWith("ий") || (last.isNotEmpty() && last.last() !in "аяоеёиыуью")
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

private data class NameGrammar(val gender: GramGender, val case: GramCase)

private fun normalizeNameKey(word: String): String =
    word.lowercase(Locale.ROOT).replace('ё', 'е')

private val KNOWN_NAME_FORMS: Map<String, NameGrammar> by lazy { buildKnownNameForms() }

private fun buildKnownNameForms(): Map<String, NameGrammar> {
    val out = mutableMapOf<String, NameGrammar>()

    fun put(form: String, gender: GramGender, case: GramCase) {
        val key = normalizeNameKey(form)
        val normalizedCase = when {
            gender == GramGender.Masculine && case == GramCase.Acc -> GramCase.Gen
            gender == GramGender.Feminine &&
                case in setOf(GramCase.Gen, GramCase.Dat, GramCase.Ins, GramCase.Prep) ->
                GramCase.Gen
            else -> case
        }
        out[key] = NameGrammar(gender, normalizedCase)
    }

    fun addMascHard(nom: String, stem: String = nom) {
        val n = nom.lowercase(Locale.ROOT)
        val s = stem.lowercase(Locale.ROOT)
        put(n, GramGender.Masculine, GramCase.Nom)
        put(s + "а", GramGender.Masculine, GramCase.Gen)
        put(s + "у", GramGender.Masculine, GramCase.Dat)
        put(s + "ом", GramGender.Masculine, GramCase.Ins)
        put(s + "е", GramGender.Masculine, GramCase.Prep)
    }

    fun addMascY(nom: String) {
        val n = nom.lowercase(Locale.ROOT)
        val stem = n.dropLast(1)
        put(n, GramGender.Masculine, GramCase.Nom)
        put(stem + "я", GramGender.Masculine, GramCase.Gen)
        put(stem + "ю", GramGender.Masculine, GramCase.Dat)
        put(stem + "ем", GramGender.Masculine, GramCase.Ins)
        put(
            if (n.endsWith("ий")) stem + "и" else stem + "е",
            GramGender.Masculine,
            GramCase.Prep,
        )
    }

    fun addMascSoft(nom: String) {
        val n = nom.lowercase(Locale.ROOT)
        val stem = n.dropLast(1)
        put(n, GramGender.Masculine, GramCase.Nom)
        put(stem + "я", GramGender.Masculine, GramCase.Gen)
        put(stem + "ю", GramGender.Masculine, GramCase.Dat)
        put(stem + "ем", GramGender.Masculine, GramCase.Ins)
        put(stem + "е", GramGender.Masculine, GramCase.Prep)
    }

    fun addMascAHard(nom: String) {
        val n = nom.lowercase(Locale.ROOT)
        val stem = n.dropLast(1)
        val gen = stem + if (stem.last() in "гкхжчшщ") "и" else "ы"
        put(n, GramGender.Masculine, GramCase.Nom)
        put(gen, GramGender.Masculine, GramCase.Gen)
        put(stem + "е", GramGender.Masculine, GramCase.Dat)
        put(stem + "у", GramGender.Masculine, GramCase.Acc)
        put(stem + "ой", GramGender.Masculine, GramCase.Ins)
        put(stem + "е", GramGender.Masculine, GramCase.Prep)
    }

    fun addMascAY(nom: String) {
        val n = nom.lowercase(Locale.ROOT)
        val stem = n.dropLast(1)
        put(n, GramGender.Masculine, GramCase.Nom)
        put(stem + "и", GramGender.Masculine, GramCase.Gen)
        put(stem + "е", GramGender.Masculine, GramCase.Dat)
        put(stem + "ю", GramGender.Masculine, GramCase.Acc)
        put(if (stem.endsWith("ь")) stem + "ёй" else stem + "ей", GramGender.Masculine, GramCase.Ins)
        if (stem.endsWith("ь")) // вариант «Ильей»
            put(stem + "ей", GramGender.Masculine, GramCase.Ins)
        put(stem + "е", GramGender.Masculine, GramCase.Prep)
    }

    fun addFemA(nom: String) {
        val n = nom.lowercase(Locale.ROOT)
        val stem = n.dropLast(1)
        val gen = stem + if (stem.last() in "гкхжчшщ") "и" else "ы"
        put(n, GramGender.Feminine, GramCase.Nom)
        put(gen, GramGender.Feminine, GramCase.Gen)
        put(stem + "е", GramGender.Feminine, GramCase.Dat)
        put(stem + "у", GramGender.Feminine, GramCase.Acc)
        put(stem + "ой", GramGender.Feminine, GramCase.Ins)
        put(stem + "ою", GramGender.Feminine, GramCase.Ins)
        put(stem + "е", GramGender.Feminine, GramCase.Prep)
    }

    fun addFemIYA(nom: String) {
        val n = nom.lowercase(Locale.ROOT)
        val stem = n.dropLast(1)
        put(n, GramGender.Feminine, GramCase.Nom)
        put(stem + "и", GramGender.Feminine, GramCase.Gen)
        put(stem + "и", GramGender.Feminine, GramCase.Dat)
        put(stem + "ю", GramGender.Feminine, GramCase.Acc)
        put(stem + "ей", GramGender.Feminine, GramCase.Ins)
        put(stem + "ею", GramGender.Feminine, GramCase.Ins)
        put(stem + "и", GramGender.Feminine, GramCase.Prep)
    }

    fun addFemYA(nom: String) {
        val n = nom.lowercase(Locale.ROOT)
        val stem = n.dropLast(1)
        put(n, GramGender.Feminine, GramCase.Nom)
        put(stem + "и", GramGender.Feminine, GramCase.Gen)
        put(stem + "е", GramGender.Feminine, GramCase.Dat)
        put(stem + "ю", GramGender.Feminine, GramCase.Acc)
        put(stem + "ей", GramGender.Feminine, GramCase.Ins)
        put(stem + "ею", GramGender.Feminine, GramCase.Ins)
        put(stem + "е", GramGender.Feminine, GramCase.Prep)
    }

    fun addFemSoft(nom: String) {
        val n = nom.lowercase(Locale.ROOT)
        val stem = n.dropLast(1)
        put(n, GramGender.Feminine, GramCase.Nom)
        put(n, GramGender.Feminine, GramCase.Acc)
        put(stem + "и", GramGender.Feminine, GramCase.Gen)
        put(stem + "и", GramGender.Feminine, GramCase.Dat)
        put(stem + "ью", GramGender.Feminine, GramCase.Ins)
        put(stem + "и", GramGender.Feminine, GramCase.Prep)
    }

    val mascHardStems = mapOf(
        "павел" to "павл",
        "пётр" to "петр",
        "лев" to "льв",
    )
    listOf(
        "александр", "карл", "иван", "михаил", "борис", "филипп", "эдуард",
        "генрих", "людовик", "фридрих", "вильгельм", "фердинанд", "иосиф", "франц",
        "рудольф", "оттон", "максимилиан", "альберт", "георг", "густав", "оскар",
        "наполеон", "бенедикт", "климент", "урбан", "сикст", "адриан", "мартин",
        "стефан", "кир", "селевк", "митридат", "нерон", "тит", "траян", "марк",
        "аврелиан", "диоклетиан", "константин", "иоанн", "фёдор", "яков", "максим",
        "павел", "пётр", "лев", "олег", "святослав", "ярослав", "владимир", "мстислав",
        "всеволод", "вячеслав", "изяслав", "святополк", "глеб", "роман", "даниил",
        "гавриил", "леопольд", "конрад", "лотарь", "пипин", "хлодвиг",
    ).forEach { nom -> addMascHard(nom, mascHardStems[nom] ?: nom) }

    listOf(
        "николай", "алексей", "андрей", "сергей", "матвей", "тимофей",
        "василий", "юрий", "дмитрий", "григорий", "георгий", "анатолий", "аркадий",
        "евгений", "иннокентий", "игнатий", "валерий", "виталий", "юлий", "сергий",
        "пий", "птолемей", "тиберий",
    ).forEach { addMascY(it) }
    listOf("игорь", "лазарь", "назарь").forEach { addMascSoft(it) }
    listOf("никита", "кузьма", "фома", "лука", "савва", "данила", "калигула", "каракалла")
        .forEach { addMascAHard(it) }
    listOf("илья", "добрыня").forEach { addMascAY(it) }

    listOf(
        "анна", "екатерина", "елизавета", "маргарита", "изабелла", "жанна",
        "христина", "кристина", "урсула", "матильда", "беатриса", "елена", "ольга",
        "ирина", "татьяна", "вера", "надежда", "людмила", "светлана", "галина",
        "нина", "марина", "валентина", "полина", "каролина", "леонора", "луиза",
        "тереза", "антуанетта", "агриппина", "мессалина", "клеопатра", "феодора",
        "матрёна", "агата", "берта", "герта", "марта", "элеонора", "алиенора",
        "иоланта", "петронилла", "александра",
    ).forEach { addFemA(it) }
    listOf(
        "мария", "софия", "виктория", "юлия", "лидия", "валерия", "наталия",
        "евгения", "анастасия", "феодосия", "евдокия", "октавия", "ливия",
        "домиция", "констанция",
    ).forEach { addFemIYA(it) }
    listOf("софья", "наталья", "дарья", "марья", "прасковья", "ефросинья")
        .forEach { addFemYA(it) }
    listOf("зоя", "аглая").forEach { addFemYA(it) }
    listOf("любовь", "рахиль", "юдифь", "руфь", "эсфирь").forEach { addFemSoft(it) }

    // У имён на -а бывают омонимичные мужские и женские формы;
    // в паре с порядковым номером исторически чаще имеется в виду правитель-мужчина.
    addMascHard("александр")
    addMascY("юлий")

    return out
}

private fun inferPersonNameGrammar(name: String, input: String, startIndex: Int): NameGrammar {
    val key = normalizeNameKey(name)
    KNOWN_NAME_FORMS[key]?.let { return it }
    val w = name.lowercase(Locale.ROOT)
    val allowed = casesForPreviousWord(previousWordBefore(input, startIndex))
    val hasDat = allowed?.contains(GramCase.Dat) == true
    val hasAcc = allowed?.contains(GramCase.Acc) == true
    val hasGen = allowed?.contains(GramCase.Gen) == true
    val hasPrep = allowed?.contains(GramCase.Prep) == true

    when {
        w.endsWith("ью") -> {
            return if (allowed?.contains(GramCase.Ins) == true) {
                NameGrammar(GramGender.Feminine, GramCase.Gen)
            } else {
                NameGrammar(GramGender.Feminine, GramCase.Acc)
            }
        }
        w.endsWith("ою") -> {
            return if (w.length <= 4) {
                NameGrammar(GramGender.Feminine, GramCase.Acc)
            } else {
                NameGrammar(GramGender.Feminine, GramCase.Gen)
            }
        }
        w.endsWith("ею") -> {
            val before = w.dropLast(2).lastOrNull()
            return if (before != null && before !in "аеёиоуыэюяь") {
                NameGrammar(GramGender.Masculine, GramCase.Dat)
            } else {
                NameGrammar(GramGender.Feminine, GramCase.Gen)
            }
        }
        w.endsWith("ёй") || w.endsWith("ой") ->
            return NameGrammar(GramGender.Feminine, GramCase.Gen)
        w.endsWith("ей") -> {
            val before = w.dropLast(2).lastOrNull()
            return if (before != null && before !in "аеёиоуыэюяь") {
                NameGrammar(GramGender.Masculine, GramCase.Nom)
            } else {
                NameGrammar(GramGender.Feminine, GramCase.Gen)
            }
        }
    }

    if (w.endsWith("ию")) {
        return when {
            hasDat && !hasAcc -> NameGrammar(GramGender.Masculine, GramCase.Dat)
            hasAcc && !hasDat -> NameGrammar(GramGender.Feminine, GramCase.Acc)
            else -> NameGrammar(GramGender.Feminine, GramCase.Acc)
        }
    }
    if (w.endsWith("аю")) return NameGrammar(GramGender.Masculine, GramCase.Dat)
    if (w.endsWith("ии")) {
        return when {
            hasPrep -> NameGrammar(GramGender.Masculine, GramCase.Prep)
            hasGen || hasDat -> NameGrammar(GramGender.Feminine, GramCase.Gen)
            else -> NameGrammar(GramGender.Feminine, GramCase.Gen)
        }
    }
    if (w.endsWith("и") || w.endsWith("ы")) {
        return NameGrammar(GramGender.Feminine, GramCase.Gen)
    }
    if (w.endsWith("ю")) return NameGrammar(GramGender.Masculine, GramCase.Dat)
    if (w.endsWith("у")) {
        return when {
            hasAcc && !hasDat -> NameGrammar(GramGender.Feminine, GramCase.Acc)
            hasDat -> NameGrammar(GramGender.Masculine, GramCase.Dat)
            allowed == null -> NameGrammar(GramGender.Masculine, GramCase.Dat)
            else -> NameGrammar(GramGender.Feminine, GramCase.Acc)
        }
    }
    if (w.endsWith("й")) return NameGrammar(GramGender.Masculine, GramCase.Nom)

    if (w.endsWith("ия")) {
        return if ((hasGen || hasAcc) && !hasPrep && !hasDat) {
            NameGrammar(GramGender.Masculine, GramCase.Gen)
        } else {
            NameGrammar(GramGender.Feminine, GramCase.Nom)
        }
    }
    if (w.endsWith("ья")) return NameGrammar(GramGender.Feminine, GramCase.Nom)
    if (w.endsWith("ея")) return NameGrammar(GramGender.Masculine, GramCase.Gen)
    if (w.endsWith("ая")) return NameGrammar(GramGender.Masculine, GramCase.Gen)
    if (w.endsWith("оя")) return NameGrammar(GramGender.Feminine, GramCase.Nom)
    if (w.endsWith("я")) {
        if (hasGen || hasAcc) return NameGrammar(GramGender.Masculine, GramCase.Gen)
        val before = w.dropLast(1).lastOrNull()
        return if (before != null && before in "аеёиоуыэюяь") {
            NameGrammar(GramGender.Feminine, GramCase.Nom)
        } else {
            NameGrammar(GramGender.Masculine, GramCase.Gen)
        }
    }
    if (w.endsWith("а")) {
        if (hasGen || hasAcc || allowed?.contains(GramCase.Ins) == true) {
            return NameGrammar(GramGender.Masculine, GramCase.Gen)
        }
        return NameGrammar(GramGender.Feminine, GramCase.Nom)
    }
    if (w.endsWith("е")) {
        val case = when {
            hasDat && !hasPrep -> GramCase.Dat
            hasPrep -> GramCase.Prep
            else -> GramCase.Dat
        }
        return NameGrammar(GramGender.Masculine, case)
    }
    return NameGrammar(GramGender.Masculine, GramCase.Nom)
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

    // «Петр I», «Карл V», «к Николаю II»
    text = Regex(
        "(?<![\\p{L}\\p{N}])([А-ЯЁ][а-яё]+)(\\s+)([IVXLCDM]+)(?![\\p{L}])",
    ).replace(text) { match ->
        val token = match.groupValues[3]
        if (token != token.uppercase(Locale.ROOT)) return@replace match.value
        val value = romanToInt(token) ?: return@replace match.value
        val name = match.groupValues[1]
        val grammar = inferPersonNameGrammar(name, text, match.range.first)
        "$name${match.groupValues[2]}${ordinalWords(value, grammar.gender, grammar.case)}"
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
            "му|ому|ему|м|ом|ем|ым|им|х|ых|их|ю|ую|ыми|ими|ою|ею)(?![\\p{L}])",
        RegexOption.IGNORE_CASE,
    ).replace(input) { match ->
        val number = match.groupValues[1].toIntOrNull() ?: return@replace match.value
        val suffix = match.groupValues[2].lowercase(Locale.ROOT)
        val ctx = extractNumberContext(input, match.range.first, match.range.last + 1)
        val nextWord = ctx.nextWords.firstOrNull().orEmpty()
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
        val agreement = resolveNumberAgreement(ctx.prevWord, ctx.nextWords, number.toLong())
        val contextCase = agreement.case
        val oblique = contextCase == GramCase.Gen || contextCase == GramCase.Dat ||
            contextCase == GramCase.Ins || contextCase == GramCase.Prep
        val gender: GramGender
        val case: GramCase
        when (suffix) {
            "й", "ой" -> {
                if (oblique) {
                    gender = GramGender.Feminine
                    case = contextCase
                } else {
                    gender = GramGender.Masculine
                    case = contextCase
                }
            }
            "ый", "ий" -> { gender = GramGender.Masculine; case = contextCase }
            "я", "ая" -> { gender = GramGender.Feminine; case = GramCase.Nom }
            "е" -> {
                val looksPlural = nextWord.endsWith("ы") || nextWord.endsWith("и") ||
                    nextWord.endsWith("ые") || nextWord.endsWith("ие")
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
            "м", "ом", "ем" -> {
                gender = GramGender.Masculine
                case = if (contextCase == GramCase.Ins) GramCase.Ins else GramCase.Prep
            }
            "ым", "им" -> { gender = GramGender.Masculine; case = GramCase.Ins }
            "ыми", "ими" -> { gender = GramGender.Plural; case = GramCase.Ins }
            "х", "ых", "их" -> { gender = GramGender.Plural; case = GramCase.Gen }
            "ю", "ую" -> { gender = GramGender.Feminine; case = GramCase.Acc }
            "ою", "ею" -> { gender = GramGender.Feminine; case = GramCase.Ins }
            else -> return@replace match.value
        }
        ordinalWords(number, gender, case)
    }

// ---------- Проценты, дроби, целые числа ----------

private val PERCENT_SINGULAR = listOf("процент", "процента", "проценту", "процент", "процентом", "проценте")
private val PERCENT_PLURAL = listOf("проценты", "процентов", "процентам", "проценты", "процентами", "процентах")

private fun convertPercents(input: String): String =
    Regex("(?<![\\p{L}\\p{N}])(\\d+(?:[.,]\\d+)?)\\s*%").replace(input) { match ->
        val raw = match.groupValues[1]
        val ctx = extractNumberContext(input, match.range.first, match.range.last + 1)
        val approxValue = raw.substringBefore(',').substringBefore('.').toLongOrNull() ?: 0L
        val agreement = resolveNumberAgreement(ctx.prevWord, ctx.nextWords, approxValue)
        var case = agreement.case
        if (ctx.prevWord == "с" || ctx.prevWord == "со") {
            val after = input.substring(match.range.last + 1).trimStart().lowercase(Locale.ROOT)
            val looksLikeRange = after.startsWith("до ") || after.startsWith("до\u00A0") ||
                after.startsWith("по ") || after.startsWith("по\u00A0")
            case = if (looksLikeRange) GramCase.Gen else GramCase.Ins
        }
        val decimal = raw.split(',', '.')
        if (decimal.size == 2) {
            val integer = decimal[0].toLongOrNull() ?: return@replace match.value
            "${decimalWordsCase(integer, decimal[1], case)} процента"
        } else {
            val value = raw.toLongOrNull() ?: return@replace match.value
            val words = cardinalWordsCase(value, GramGender.Masculine, case, animate = false)
            val noun = if (case == GramCase.Nom || case == GramCase.Acc) {
                russianPlural(value, "процент", "процента", "процентов")
            } else if (isSingularEnding(value)) {
                PERCENT_SINGULAR[case.ordinal]
            } else {
                PERCENT_PLURAL[case.ordinal]
            }
            "$words $noun"
        }
    }

private fun convertDecimals(input: String): String =
    Regex("(?<![\\p{L}\\p{N}])(\\d+)[.,](\\d+)(?![\\p{L}\\p{N}])").replace(input) { match ->
        val integer = match.groupValues[1].toLongOrNull() ?: return@replace match.value
        val ctx = extractNumberContext(input, match.range.first, match.range.last + 1)
        val agreement = resolveNumberAgreement(ctx.prevWord, ctx.nextWords, integer)
        var case = agreement.case
        if (ctx.prevWord == "с" || ctx.prevWord == "со") {
            val after = input.substring(match.range.last + 1).trimStart().lowercase(Locale.ROOT)
            val looksLikeRange = after.startsWith("до ") || after.startsWith("до\u00A0") ||
                after.startsWith("по ") || after.startsWith("по\u00A0")
            case = if (looksLikeRange) GramCase.Gen else GramCase.Ins
        }
        decimalWordsCase(integer, match.groupValues[2], case)
    }

private fun decimalWords(integer: Long, fraction: String): String =
    decimalWordsCase(integer, fraction, GramCase.Nom)

private fun decimalWordsCase(integer: Long, fraction: String, case: GramCase): String {
    if (fraction.length > 3) {
        return "${cardinalWordsCase(integer, GramGender.Feminine, case, false)} " +
            "запятая ${digitWords(fraction)}"
    }
    val numerator = fraction.toIntOrNull() ?: 0
    val integerWords = cardinalWordsCase(integer, GramGender.Feminine, case, animate = false)
    val whole = if (isSingularEnding(integer)) {
        when (case) {
            GramCase.Nom -> "целая"
            GramCase.Acc -> "целую"
            GramCase.Gen, GramCase.Dat, GramCase.Ins, GramCase.Prep -> "целой"
        }
    } else {
        when (case) {
            GramCase.Nom, GramCase.Gen, GramCase.Acc, GramCase.Prep -> "целых"
            GramCase.Dat -> "целым"
            GramCase.Ins -> "целыми"
        }
    }
    val fractionWords = cardinalWordsCase(numerator.toLong(), GramGender.Feminine, case, false)
    val denominatorBase = when (fraction.length) {
        1 -> "десятый"
        2 -> "сотый"
        3 -> "тысячный"
        else -> ""
    }
    val singularFraction = isSingularEnding(numerator.toLong())
    val denominator = if (singularFraction) {
        inflectOrdinal(denominatorBase, GramGender.Feminine, case)
    } else {
        val denomCase = if (case == GramCase.Nom || case == GramCase.Acc) {
            GramCase.Gen
        } else {
            case
        }
        inflectOrdinal(denominatorBase, GramGender.Plural, denomCase)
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

private const val NUMBER_KEYWORD_PATTERN =
    "(?:" +
        "век|веке|века|веку|веком|веки|веков|веках|векам|веками|" +
        "год|году|года|годом|годы|годов|годах|годе|годам|годами|" +
        "том|томе|тома|тому|томом|томы|томов|томах|томам|томами|" +
        "глава|главе|главы|главу|главой|глав|главам|главами|главах|" +
        "часть|части|частью|частей|частям|частями|частях|" +
        "книга|книге|книги|книгу|книгой|книг|книгам|книгами|книгах|" +
        "песнь|песни|песнью|песней|песен|песням|песнями|песнях|" +
        "сцена|сцене|сцены|сцену|сценой|сцен|сценам|сценами|сценах|" +
        "действие|действии|действия|действию|действием|действий|действиям|действиями|действиях|" +
        "отдел|отделе|отдела|отделу|отделом|отделы|отделов|отделам|отделами|отделах|" +
        "раздел|разделе|раздела|разделу|разделом|разделы|разделов|разделам|разделами|разделах|" +
        "столетие|столетии|столетия|столетию|столетием|столетий|столетиям|столетиями|столетиях|" +
        "тысячелетие|тысячелетии|тысячелетия|тысячелетию|тысячелетием|тысячелетий|тысячелетиям|тысячелетиями|тысячелетиях" +
        ")"

private val NON_REGAL_FOLLOWERS = setOf(
    "лет", "год", "года", "году", "годов", "годами", "годика", "годиков",
    "месяц", "месяца", "месяцев", "неделю", "недели", "недель",
    "день", "дня", "дней", "час", "часа", "часов", "минуту", "минуты",
    "минут", "секунду", "секунды", "секунд", "раз", "раза",
    "человек", "человека", "людей", "детей", "ребёнка", "ребенка",
    "книг", "книги", "книгу", "страниц", "страницы", "глав", "главы",
    "процентов", "процента", "рублей", "рубля", "долларов", "копеек",
    "шагов", "слов", "строк", "томов",
)

private fun expandArabicOrdinals(input: String): String {
    var text = Regex(
        "(?<![\\p{L}\\p{N}])($NUMBER_KEYWORD_PATTERN)(\\s+)(\\d{1,4})(?![\\p{L}\\p{N}])",
        RegexOption.IGNORE_CASE,
    ).replace(input) { match ->
        val keyword = match.groupValues[1]
        val value = match.groupValues[3].toIntOrNull() ?: return@replace match.value
        if (value <= 0) return@replace match.value
        val (gender, case) = grammarForKeyword(keyword, input, match.range.first)
        "$keyword${match.groupValues[2]}${ordinalWords(value, gender, case)}"
    }

    val source = text
    text = Regex(
        "(?<![\\p{L}\\p{N}])([А-ЯЁ][а-яё]+)(\\s+)(\\d{1,2})(?![\\p{L}\\p{N}])",
    ).replace(source) { match ->
        val name = match.groupValues[1]
        val value = match.groupValues[3].toIntOrNull() ?: return@replace match.value
        if (value !in 1..99) return@replace match.value
        if (normalizeNameKey(name) !in KNOWN_NAME_FORMS) return@replace match.value
        val ctx = extractNumberContext(source, match.range.first, match.range.last + 1)
        if (ctx.nextWords.firstOrNull().orEmpty() in NON_REGAL_FOLLOWERS) {
            return@replace match.value
        }
        val grammar = inferPersonNameGrammar(name, source, match.range.first)
        "$name${match.groupValues[2]}${ordinalWords(value, grammar.gender, grammar.case)}"
    }
    return text
}

private fun convertIntegers(input: String): String =
    Regex("(?<![\\p{L}\\p{N}])(\\d+)(?![\\p{L}\\p{N}])").replace(input) { match ->
        val raw = match.groupValues[1]
        if (raw.length > 1 && raw.startsWith('0')) return@replace digitWords(raw)
        val value = raw.toLongOrNull()
        if (value == null || raw.length > 12) return@replace digitWords(raw)
        val ctx = extractNumberContext(input, match.range.first, match.range.last + 1)
        val agreement = resolveNumberAgreement(ctx.prevWord, ctx.nextWords, value)
        val lastDigit = (value % 10).toInt()
        val gender = guessNumberGender(ctx.nextWords, lastDigit, agreement.case)
        cardinalWordsCase(value, gender, agreement.case, agreement.animate)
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
    text = Regex(
        "(?<![\\p{L}\\p{N}])([оО])\\s+(?=(?:одн[а-яё]*|одиннадцат[а-яё]*)(?![а-яё]))",
    ).replace(text) { match ->
        if (match.groupValues[1] == "О") "Об " else "об "
    }
    text = Regex("(?<![\\p{L}\\p{N}])([сС])\\s+ста(?![а-яё])").replace(text) { match ->
        if (match.groupValues[1] == "С") "Со ста" else "со ста"
    }
    text = Regex("(?<![\\p{L}\\p{N}])([вВ])\\s+(втор[а-яё]+)").replace(text) { match ->
        val prefix = if (match.groupValues[1] == "В") "Во " else "во "
        prefix + match.groupValues[2]
    }
    return text.trim()
}

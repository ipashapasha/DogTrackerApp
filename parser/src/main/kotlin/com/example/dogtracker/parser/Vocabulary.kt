package com.example.dogtracker.parser

import java.time.DayOfWeek
import java.time.LocalTime

/** Word lists for RU and EN. Everything is compared after normalization (lower case, ё→е). */
internal object Vocabulary {

    /** How a stem matches a token. */
    class Stem(val text: String, val exact: Boolean = false, val isDrug: Boolean = false)

    private fun prefix(vararg stems: String) = stems.map { Stem(it) }
    private fun exact(vararg words: String) = words.map { Stem(it, exact = true) }
    private fun drugs(vararg stems: String) = stems.map { Stem(it, isDrug = true) }

    val procedureStems: Map<ProcedureKind, List<Stem>> = mapOf(
        ProcedureKind.FLEA_TICK to prefix("клещ", "блох", "flea", "tick") +
            drugs("бравекто", "симпарик", "нексгард", "nexgard", "bravecto", "simparica"),
        ProcedureKind.DEWORM to prefix("глист", "worm", "deworm") +
            drugs("мильбемакс", "дронтал", "milbemax", "drontal"),
        ProcedureKind.NAILS to prefix("когт", "nail", "claw"),
        ProcedureKind.BATH to prefix("купа", "мыл", "мыт", "bath", "wash"),
        ProcedureKind.VACCINE to prefix("привив", "вакцин", "бешенств", "vaccin", "rabies", "shot"),
    )

    /** "стриг" means nails when next to "когт" or when no other procedure is named. */
    val nailsWeakStem = Stem("стриг")

    val weightStems: List<Stem> =
        exact("вес", "веса", "весом", "весу", "kg", "кг", "lb", "lbs") +
            prefix("весит", "взвес", "кило", "грамм", "weigh", "kilo", "gram", "pound", "фунт")

    val poundStems = prefix("pound", "фунт") + exact("lb", "lbs")
    val gramStems = prefix("грамм", "gram") + exact("г", "g")

    /** Russian verb prefixes, so "искупал", "помыли", "подстриг" match "купа", "мыл", "стриг". */
    val verbPrefixes = listOf("", "ис", "вы", "по", "на", "под", "пере", "об", "от", "с")

    /** Words around profile facts ("родился в марте", "зовут Арчи", "порода лабрадор"); not a name or breed. */
    val profileFillers: Set<String> = setOf(
        "родился", "родилась", "рожден", "рождена", "день", "рождения", "зовут", "кличка", "порода", "породы",
        "возраст", "лет", "года", "год", "месяцев", "у", "нас", "меня", "это", "наш", "наша", "мой", "моя",
        "born", "named", "name", "breed", "age", "years", "old", "our", "my", "this", "he's", "she's",
    )

    /** Words that carry no meaning for the record; also ignored when looking for a drug name. */
    val fillers: Set<String> = setOf(
        // RU
        "дал", "дала", "дали", "дать", "сделал", "сделала", "сделали", "таблетку", "таблетка", "таблетки",
        "таблеткой", "капли", "капель", "капнул", "капнули", "укол", "уколол", "от", "для", "и", "в", "во",
        "на", "с", "со", "по", "к", "у", "уже", "нет", "не", "а", "ну", "это", "мы", "я", "он", "она", "ему",
        "ей", "его", "ее", "собаке", "собаку", "собака", "пса", "псу", "был", "была", "было", "прошлый",
        "прошлой", "прошлую", "около", "примерно", "где-то", "сейчас", "обработал", "обработали",
        "обработка", "поставили", "поставил", "нам", "ему", "еще", "ещё", "вот", "так", "там",
        // EN
        "gave", "give", "given", "did", "done", "the", "a", "an", "pill", "pills", "tablet", "drops", "for",
        "on", "at", "in", "and", "no", "not", "took", "had", "got", "him", "her", "it", "dog", "we", "i",
        "was", "is", "his", "of", "to", "about", "around", "trimmed", "treated", "treatment", "just", "now", "last",
    )

    /** Fillers that make a date-only phrase a correction ("нет, позавчера"). */
    val correctionWords: Set<String> = setOf("нет", "не", "а", "no", "not", "actually")

    val monthsGenitive = mapOf(
        "января" to 1, "февраля" to 2, "марта" to 3, "апреля" to 4, "мая" to 5, "июня" to 6,
        "июля" to 7, "августа" to 8, "сентября" to 9, "октября" to 10, "ноября" to 11, "декабря" to 12,
    )
    val monthsNominative = mapOf(
        "январь" to 1, "февраль" to 2, "март" to 3, "апрель" to 4, "май" to 5, "июнь" to 6,
        "июль" to 7, "август" to 8, "сентябрь" to 9, "октябрь" to 10, "ноябрь" to 11, "декабрь" to 12,
        "январе" to 1, "феврале" to 2, "марте" to 3, "апреле" to 4, "мае" to 5, "июне" to 6,
        "июле" to 7, "августе" to 8, "сентябре" to 9, "октябре" to 10, "ноябре" to 11, "декабре" to 12,
    )
    val monthsEn = mapOf(
        "january" to 1, "february" to 2, "march" to 3, "april" to 4, "may" to 5, "june" to 6,
        "july" to 7, "august" to 8, "september" to 9, "october" to 10, "november" to 11, "december" to 12,
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "jun" to 6, "jul" to 7, "aug" to 8,
        "sep" to 9, "sept" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
    )

    fun month(word: String): Int? = monthsGenitive[word] ?: monthsNominative[word] ?: monthsEn[word]

    val weekdays = mapOf(
        "понедельник" to DayOfWeek.MONDAY, "вторник" to DayOfWeek.TUESDAY, "среду" to DayOfWeek.WEDNESDAY,
        "среда" to DayOfWeek.WEDNESDAY, "четверг" to DayOfWeek.THURSDAY, "пятницу" to DayOfWeek.FRIDAY,
        "пятница" to DayOfWeek.FRIDAY, "субботу" to DayOfWeek.SATURDAY, "суббота" to DayOfWeek.SATURDAY,
        "воскресенье" to DayOfWeek.SUNDAY,
        "monday" to DayOfWeek.MONDAY, "tuesday" to DayOfWeek.TUESDAY, "wednesday" to DayOfWeek.WEDNESDAY,
        "thursday" to DayOfWeek.THURSDAY, "friday" to DayOfWeek.FRIDAY, "saturday" to DayOfWeek.SATURDAY,
        "sunday" to DayOfWeek.SUNDAY,
    )

    /** Days back from today; negative ones are ahead ("завтра" is a plan). */
    val relativeDays = mapOf(
        "сегодня" to 0L, "вчера" to 1L, "позавчера" to 2L, "завтра" to -1L, "послезавтра" to -2L,
        "today" to 0L, "yesterday" to 1L, "tonight" to 0L, "tomorrow" to -1L,
    )

    val dayUnits = setOf("день", "дня", "дней", "сутки", "суток", "day", "days")
    val weekUnits = setOf("неделю", "недели", "недель", "неделя", "week", "weeks")
    val monthUnits = setOf("месяц", "месяца", "месяцев", "month", "months")
    val yearUnits = setOf("год", "года", "лет", "year", "years")
    val agoWords = setOf("назад", "ago")

    /** "через неделю", "in a week": the amount that follows is ahead of today. */
    val aheadWords = setOf("через", "in")

    /** "в следующий понедельник", "next Monday". */
    val nextWords = setOf("следующий", "следующую", "следующее", "следующая", "next")

    val partsOfDay = mapOf(
        "утром" to LocalTime.of(9, 0), "утра" to LocalTime.of(9, 0),
        "днем" to LocalTime.of(14, 0),
        "вечером" to LocalTime.of(20, 0), "вечера" to LocalTime.of(20, 0),
        "ночью" to LocalTime.of(23, 0), "ночи" to LocalTime.of(23, 0),
        "morning" to LocalTime.of(9, 0), "afternoon" to LocalTime.of(14, 0),
        "evening" to LocalTime.of(20, 0), "tonight" to LocalTime.of(20, 0), "night" to LocalTime.of(23, 0),
    )

    val yearWords = setOf("года", "год", "г")

    val halfRu = "половиной"
}

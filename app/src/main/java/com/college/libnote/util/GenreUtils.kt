package com.college.libnote.util

object GenreUtils {
    private val GENRE_EN_TO_RU = mapOf(
        "fiction" to "Художественная литература",
        "history" to "История",
        "science" to "Наука",
        "computers" to "Программирование и IT",
        "philosophy" to "Философия",
        "psychology" to "Психология",
        "business & economics" to "Экономика и бизнес",
        "economics" to "Экономика",
        "biography & autobiography" to "Биографии",
        "poetry" to "Поэзия",
        "drama" to "Драматургия",
        "art" to "Искусство",
        "education" to "Образование",
        "mathematics" to "Математика",
        "medical" to "Медицина",
        "law" to "Право",
        "political science" to "Политология",
        "religion" to "Религия",
        "self-help" to "Саморазвитие",
        "juvenile fiction" to "Детская литература",
        "young adult fiction" to "Подростковая литература",
        "literary criticism" to "Литературоведение",
        "social science" to "Социология"
    )

    val SEARCH_GENRE_OPTIONS = listOf(
        "Художественная литература",
        "История",
        "Наука",
        "Программирование и IT",
        "Философия",
        "Психология",
        "Экономика",
        "Биографии",
        "Поэзия",
        "Искусство",
        "Медицина",
        "Право"
    )

    val POPULAR_CATEGORIES = listOf(
        "Художественная литература",
        "История",
        "Наука",
        "Психология",
        "Философия",
        "Программирование и IT",
        "Экономика",
        "Биографии",
        "Поэзия"
    )

    fun translateGenreToRu(rawGenre: String): String {
        val clean = rawGenre.trim()
        return GENRE_EN_TO_RU[clean.lowercase()] ?: clean
    }
}

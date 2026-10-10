package ru.voboost.clustermedia.navi

/** Distance text of navigation notifications ("310 м", "1,2 км", "0.5 mi") to meters. */
object DistanceParser {
    // Unit must not be followed by a letter: "25 мин" is time, not meters (\b is ASCII only)
    private val pattern = Regex("""(\d+(?:[.,]\d+)?)\s*(км|km|м|m|mi|ft)(?!\p{L})""", RegexOption.IGNORE_CASE)
    private const val METERS_IN_MILE = 1609.344
    private const val METERS_IN_FOOT = 0.3048

    fun meters(text: String?): Int? {
        val match = pattern.find(text ?: return null) ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val factor =
            when (match.groupValues[2].lowercase()) {
                "км", "km" -> 1000.0
                "mi" -> METERS_IN_MILE
                "ft" -> METERS_IN_FOOT
                else -> 1.0
            }
        return Math.round(value * factor).toInt()
    }
}

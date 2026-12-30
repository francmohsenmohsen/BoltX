package app.boltx.data

/** Flag colours (ARGB) of common exit countries, for Noir's «رنگ پرچم هنگام اتصال». Purely visual. */
object FlagColors {
    private val table: Map<String, List<Long>> = mapOf(
        "DE" to listOf(0xFF000000, 0xFFDD0000, 0xFFFFCE00),
        "NL" to listOf(0xFFAE1C28, 0xFFFFFFFF, 0xFF21468B),
        "US" to listOf(0xFFB22234, 0xFFFFFFFF, 0xFF3C3B6E),
        "GB" to listOf(0xFF012169, 0xFFFFFFFF, 0xFFC8102E),
        "FR" to listOf(0xFF0055A4, 0xFFFFFFFF, 0xFFEF4135),
        "TR" to listOf(0xFFE30A17, 0xFFFFFFFF),
        "FI" to listOf(0xFFFFFFFF, 0xFF002F6C),
        "JP" to listOf(0xFFFFFFFF, 0xFFBC002D),
        "SE" to listOf(0xFF006AA7, 0xFFFECC00),
        "CH" to listOf(0xFFDA291C, 0xFFFFFFFF),
        "LT" to listOf(0xFFFDB913, 0xFF006A44, 0xFFC1272D),
        "SG" to listOf(0xFFEF3340, 0xFFFFFFFF),
        "CA" to listOf(0xFFD80621, 0xFFFFFFFF),
        "IT" to listOf(0xFF009246, 0xFFFFFFFF, 0xFFCE2B37),
        "AL" to listOf(0xFFE41E20, 0xFF000000),
        "AT" to listOf(0xFFED2939, 0xFFFFFFFF),
        "PL" to listOf(0xFFFFFFFF, 0xFFDC143C),
        "ES" to listOf(0xFFAA151B, 0xFFF1BF00),
    )

    val codes: Set<String> get() = table.keys

    /** The flag's colours for a country code (any case, "uk" = GB); null when unknown, so the hero stays monochrome. */
    fun of(code: String?): List<Long>? {
        val c = code?.trim()?.uppercase()?.let { if (it == "UK") "GB" else it } ?: return null
        return table[c]
    }
}

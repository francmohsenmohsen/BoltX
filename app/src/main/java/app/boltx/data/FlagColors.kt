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

    /** Flags whose stripes are vertical (for the dot-matrix flag hero). */
    private val verticalStripes = setOf("BE", "FR", "IT", "IE", "RO", "MD", "MX", "NG", "CI", "ML", "TD", "GN", "PE", "CA", "GT", "MN", "AD", "BB", "CM", "SN", "VC", "PK")

    fun vertical(code: String?): Boolean = code?.trim()?.uppercase() in verticalStripes

    /** Every country with flag colours: the hand-tuned table above plus every flag BoltX ships (FlagPalettes). */
    val codes: Set<String> get() = table.keys + FlagPalettes.table.keys

    /**
     * The flag's colours for a country code (any case, "uk" = GB): the hand-tuned table first, then the colours measured
     * from the shipped flag image (build.14: Belgium and every other exit country without a hand-tuned entry stayed
     * monochrome). Null only for a code BoltX has no flag for.
     */
    fun of(code: String?): List<Long>? {
        val c = code?.trim()?.uppercase()?.let { if (it == "UK") "GB" else it }?.takeIf { it.length == 2 } ?: return null
        return table[c] ?: FlagPalettes.table[c]?.toList()
    }
}

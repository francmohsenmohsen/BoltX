package app.boltx.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** «رابط کاربری» settings: purely visual, never read by the VPN engines. */
enum class ThemeMode { Dark, Light, System }
enum class PageAnim { Rise, Fade, Slide, Zoom, None }
enum class Design { BoltX, Noir }
enum class NoirHero { Simple, Glow, Tunnel }
enum class ExitBoard { Flip, Plain }
enum class ConnectStyle { Pill, Ring, Slide }
enum class HomeBlock { Exit, Speed, Quick, Plan }
enum class RowDensity { Compact, Normal, Open }
enum class NoirFont { Archivo, Wide, System }
enum class Digits { Tabular, Proportional }

data class NoirPrefs(
    val radius: Int = 26,
    val hero: NoirHero = NoirHero.Glow,
    val stars: Boolean = false,
    val connectGlow: Boolean = true,
    /** «رنگ پرچم هنگام اتصال»: hero takes the exit country's flag colours while connected. */
    val flagColors: Boolean = true,
    val exitBoard: ExitBoard = ExitBoard.Flip,
    val connect: ConnectStyle = ConnectStyle.Pill,
    val blocks: List<HomeBlock> = HomeBlock.entries,
    val hidden: Set<HomeBlock> = emptySet(),
    val dockGlass: Boolean = true,
    val dockBlur: Int = 50,
    val rowFlag: Boolean = true,
    val rowSignal: Boolean = true,
    val rowPing: Boolean = true,
    val rowProtocol: Boolean = true,
    val density: RowDensity = RowDensity.Normal,
    val font: NoirFont = NoirFont.Archivo,
    val digits: Digits = Digits.Tabular,
    val springPress: Boolean = true,
    val tilt: Boolean = false,
    val rollingDigits: Boolean = true,
    val haptics: Boolean = true,
)

data class Appearance(
    val theme: ThemeMode = ThemeMode.Dark,
    /** Percent, 50..200. */
    val scale: Int = 100,
    val reduceMotion: Boolean = false,
    val pageAnim: PageAnim = PageAnim.Rise,
    /** Multiplier, 0.5..2. */
    val animSpeed: Float = 1f,
    val design: Design = Design.BoltX,
    val noir: NoirPrefs = NoirPrefs(),
) {
    fun resetNoir() = copy(noir = NoirPrefs())

    fun toMap(): Map<String, String> = buildMap {
        put("theme", theme.name); put("scale", scale.toString()); put("reduceMotion", reduceMotion.toString())
        put("pageAnim", pageAnim.name); put("animSpeed", animSpeed.toString()); put("design", design.name)
        val n = noir
        put("noir.radius", n.radius.toString()); put("noir.hero", n.hero.name); put("noir.stars", n.stars.toString())
        put("noir.connectGlow", n.connectGlow.toString()); put("noir.flagColors", n.flagColors.toString()); put("noir.exitBoard", n.exitBoard.name); put("noir.connect", n.connect.name)
        put("noir.blocks", n.blocks.joinToString(",") { it.name }); put("noir.hidden", n.hidden.joinToString(",") { it.name })
        put("noir.dockGlass", n.dockGlass.toString()); put("noir.dockBlur", n.dockBlur.toString())
        put("noir.rowFlag", n.rowFlag.toString()); put("noir.rowSignal", n.rowSignal.toString())
        put("noir.rowPing", n.rowPing.toString()); put("noir.rowProtocol", n.rowProtocol.toString())
        put("noir.density", n.density.name); put("noir.font", n.font.name); put("noir.digits", n.digits.name)
        put("noir.springPress", n.springPress.toString()); put("noir.tilt", n.tilt.toString())
        put("noir.rollingDigits", n.rollingDigits.toString()); put("noir.haptics", n.haptics.toString())
    }

    companion object {
        const val SCALE_MIN = 50
        const val SCALE_MAX = 200
        const val RADIUS_MAX = 40

        fun clampScale(v: Int) = v.coerceIn(SCALE_MIN, SCALE_MAX)
        fun clampSpeed(v: Float) = if (v.isNaN()) 1f else v.coerceIn(0.5f, 2f)

        /** Parses the custom-size field ("115", "115%", "۱۱۵"); null when it is not a number. Result is clamped. */
        fun parseScale(text: String): Int? {
            val ascii = text.trim().removeSuffix("%").trim().map { c ->
                when (c) { in '۰'..'۹' -> '0' + (c - '۰'); in '٠'..'٩' -> '0' + (c - '٠'); else -> c }
            }.joinToString("")
            return ascii.toIntOrNull()?.let(::clampScale)
        }

        /** Normalises a saved block order: every block exactly once, unknown names dropped, missing ones appended. */
        fun normaliseBlocks(names: List<String>): List<HomeBlock> {
            val seen = LinkedHashSet<HomeBlock>()
            names.forEach { n -> HomeBlock.entries.firstOrNull { it.name == n.trim() }?.let(seen::add) }
            HomeBlock.entries.forEach(seen::add)
            return seen.toList()
        }

        fun fromMap(m: Map<String, String>): Appearance {
            val d = Appearance(); val dn = NoirPrefs()
            fun b(k: String, def: Boolean) = m[k]?.toBooleanStrictOrNull() ?: def
            fun i(k: String, def: Int) = m[k]?.toIntOrNull() ?: def
            fun <E : Enum<E>> e(k: String, values: Array<E>, def: E) = values.firstOrNull { it.name == m[k] } ?: def
            return Appearance(
                theme = e("theme", ThemeMode.values(), d.theme),
                scale = clampScale(i("scale", d.scale)),
                reduceMotion = b("reduceMotion", d.reduceMotion),
                pageAnim = e("pageAnim", PageAnim.values(), d.pageAnim),
                animSpeed = clampSpeed(m["animSpeed"]?.toFloatOrNull() ?: d.animSpeed),
                design = e("design", Design.values(), d.design),
                noir = NoirPrefs(
                    radius = i("noir.radius", dn.radius).coerceIn(0, RADIUS_MAX),
                    hero = e("noir.hero", NoirHero.values(), dn.hero),
                    stars = b("noir.stars", dn.stars),
                    connectGlow = b("noir.connectGlow", dn.connectGlow),
                    flagColors = b("noir.flagColors", dn.flagColors),
                    exitBoard = e("noir.exitBoard", ExitBoard.values(), dn.exitBoard),
                    connect = e("noir.connect", ConnectStyle.values(), dn.connect),
                    blocks = m["noir.blocks"]?.let { normaliseBlocks(it.split(',')) } ?: dn.blocks,
                    hidden = m["noir.hidden"]?.split(',')?.mapNotNull { n -> HomeBlock.entries.firstOrNull { it.name == n.trim() } }?.toSet() ?: dn.hidden,
                    dockGlass = b("noir.dockGlass", dn.dockGlass),
                    dockBlur = i("noir.dockBlur", dn.dockBlur).coerceIn(0, 100),
                    rowFlag = b("noir.rowFlag", dn.rowFlag),
                    rowSignal = b("noir.rowSignal", dn.rowSignal),
                    rowPing = b("noir.rowPing", dn.rowPing),
                    rowProtocol = b("noir.rowProtocol", dn.rowProtocol),
                    density = e("noir.density", RowDensity.values(), dn.density),
                    font = e("noir.font", NoirFont.values(), dn.font),
                    digits = e("noir.digits", Digits.values(), dn.digits),
                    springPress = b("noir.springPress", dn.springPress),
                    tilt = b("noir.tilt", dn.tilt),
                    rollingDigits = b("noir.rollingDigits", dn.rollingDigits),
                    haptics = b("noir.haptics", dn.haptics),
                ),
            )
        }
    }
}

/** Moves [b] one step up (-1) or down (+1) in the order; no-op at the ends. */
fun List<HomeBlock>.moved(b: HomeBlock, step: Int): List<HomeBlock> {
    val i = indexOf(b); val j = i + step
    if (i < 0 || j !in indices) return this
    return toMutableList().also { it[i] = it[j]; it[j] = b }
}

val Context.appearanceDataStore: DataStore<Preferences> by preferencesDataStore(name = "appearance")

/** Persists [Appearance] in its own DataStore file, one string key per setting. */
class AppearanceStore(private val ds: DataStore<Preferences>, private val scope: CoroutineScope) {
    suspend fun read(): Appearance =
        Appearance.fromMap(ds.data.first().asMap().entries.mapNotNull { (k, v) -> (v as? String)?.let { k.name to it } }.toMap())

    suspend fun write(a: Appearance) {
        ds.edit { p ->
            p.clear()
            a.toMap().forEach { (k, v) -> p[stringPreferencesKey(k)] = v }
        }
    }

    fun load(onLoaded: (Appearance) -> Unit) { scope.launch { onLoaded(read()) } }
    fun save(a: Appearance) { scope.launch { write(a) } }
}

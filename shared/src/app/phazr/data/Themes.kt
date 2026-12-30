package app.phazr.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** A look of the user's own. Colours are ARGB; whether it is a dark or a light one follows from [ground]. */
@Serializable
data class CustomTheme(
    val id: String, val name: String,
    val ground: Long, val panel: Long, val text: Long, val accent: Long, val second: Long,
    /** The song's cover lends its colours; the ground, panels and text stay as chosen. */
    val cover: Boolean = false,
) {
    val dark: Boolean get() = Themes.light(ground) < 0.2f
}

object Themes {
    const val SIGNATURE = "phazr-gold"
    /** Not a set of colours but a look of its own: the phone lends the palette, [Settings.look] says how bright. */
    const val MATERIAL = "material"; const val MATERIAL_NAME = "Material 3"
    val builtIn = listOf(
        CustomTheme(SIGNATURE, "Phazr Gold", 0xFF0A090C, 0xFF17151B, 0xFFFBF6EA, 0xFFE9BC5B, 0xFF8A5A1E),
        CustomTheme("phazr-ultraviolet", "Ultraviolet", 0xFF0B0814, 0xFF191327, 0xFFF4F0FF, 0xFFA98BFF, 0xFF4B2FD6),
        CustomTheme("phazr-aurora", "Aurora", 0xFF06100F, 0xFF0F1F1D, 0xFFEAFBF6, 0xFF45E0B4, 0xFF2B6BE0),
        CustomTheme("phazr-crimson", "Crimson Noir", 0xFF0D0608, 0xFF1F1014, 0xFFFFF0F1, 0xFFFF5C74, 0xFF7A1238),
        CustomTheme("phazr-cobalt", "Deep Cobalt", 0xFF060A14, 0xFF101A2E, 0xFFEDF3FF, 0xFF6BA6FF, 0xFF1C3FA8),
        CustomTheme("phazr-ember", "Ember", 0xFF0F0906, 0xFF21150E, 0xFFFFF4EC, 0xFFFF9350, 0xFFB0301C),
        CustomTheme("phazr-void", "Void", 0xFF000000, 0xFF141416, 0xFFFFFFFF, 0xFFE4E6EB, 0xFF5E636E),
        CustomTheme("phazr-ivory", "Ivory", 0xFFF6F1E6, 0xFFFFFDF8, 0xFF1E1A12, 0xFF8A5F12, 0xFFD9B469),
        CustomTheme("phazr-arctic", "Arctic", 0xFFECF2F8, 0xFFFFFFFF, 0xFF0F1A26, 0xFF1C5FC4, 0xFF67C2E8),
        CustomTheme("phazr-rose", "Rose Quartz", 0xFFF9EEF1, 0xFFFFFBFC, 0xFF2A141B, 0xFFB02A5C, 0xFFEFA0B8),
    )
    fun of(s: Settings): CustomTheme? = s.theme?.let { id -> s.themes.firstOrNull { it.id == id } ?: builtIn.firstOrNull { it.id == id } }

    /** Relative luminance, as WCAG counts it. */
    fun light(argb: Long): Float {
        fun part(shift: Int): Double { val v = ((argb shr shift) and 255) / 255.0; return if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4) }
        return (0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)).toFloat()
    }
    /** "#E9BC5B", "e9bc5b" or "#fb5"; null for anything else. */
    fun hex(text: String): Long? {
        val t = text.trim().removePrefix("#")
        val six = when (t.length) { 3 -> t.map { "$it$it" }.joinToString(""); 6 -> t; else -> return null }
        return six.toLongOrNull(16)?.takeIf { it >= 0 && six.none { c -> c == '-' || c == '+' } }?.let { it or 0xFF000000 }
    }
    fun hex(argb: Long) = "#%06X".format(argb and 0xFFFFFF)

    @Serializable private data class Shared(val phazrTheme: Int = 0, val theme: CustomTheme)
    fun write(t: CustomTheme): String = json.encodeToString(Shared(1, t))
    /** A theme from a file: always a new one of the user's, never in the place of another. */
    fun read(text: String): CustomTheme {
        val s = runCatching { json.decodeFromString<Shared>(text.trim().removePrefix("\uFEFF")) }.getOrNull()?.takeIf { it.phazrTheme == 1 } ?: throw java.io.IOException("This file isn't a Phazr theme")
        fun solid(c: Long) = (c and 0xFFFFFF) or 0xFF000000
        return s.theme.let { it.copy(id = fresh(), name = it.name.trim().take(40).ifEmpty { "Theme" }, ground = solid(it.ground), panel = solid(it.panel), text = solid(it.text), accent = solid(it.accent), second = solid(it.second)) }
    }
    fun fresh() = "own-" + java.util.UUID.randomUUID()
}

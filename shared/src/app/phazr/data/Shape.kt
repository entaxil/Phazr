package app.phazr.data

import kotlinx.serialization.Serializable

/** How the song's progress is drawn. */
@Serializable enum class Seek(val label: String) { Line("Line"), Wave("Wavy"), Sound("Sound") }
/** The outline of the cover on the player. */
@Serializable enum class CoverShape(val label: String) { Square("Square"), Rounded("Round"), Soft("Soft"), Circle("Circle"), Cookie("Cookie") }
@Serializable enum class CoverSize(val label: String, val share: Float) { Small("Small", 0.70f), Medium("Medium", 0.85f), Large("Large", 1f) }

/** What can be left out of the player: the name in the settings file, and the one people read. */
object PlayerParts {
    val full = listOf("shuffle" to "Shuffle", "repeat" to "Repeat", "like" to "Like", "moment" to "Save a moment", "download" to "Download", "volume" to "Volume and controls", "float" to "Small player", "faces" to "Player, Lyrics and Up next")
    val mini = listOf("mini-like" to "Like", "mini-previous" to "Previous", "mini-next" to "Next")
    val hidden = setOf("mini-previous")
}
fun Settings.shows(part: String) = part !in playerHidden

/** The pages at the foot of the screen. Home and Search always stay: without them there would be no way back to them. */
object NavParts {
    const val MOST = 6
    val all = listOf("home" to "Home", "explore" to "Explore", "library" to "Library", "search" to "Search", "downloads" to "Downloads", "radio" to "Radio", "studio" to "Studio", "settings" to "Settings")
    val fixed = setOf("home", "search"); val hidden = setOf("downloads", "radio", "studio", "settings")
    fun order(s: Settings): List<String> { val known = all.map { it.first }; return s.navOrder.filter { it in known }.distinct().let { it + (known - it.toSet()) } }
    fun shown(s: Settings): List<String> = order(s).filter { it in fixed || it !in s.navHidden }.let { l -> var extra = MOST - fixed.size; l.filter { it in fixed || extra-- > 0 } }
    fun own(s: Settings) = s.navOrder.isNotEmpty() || s.navHidden != hidden
}

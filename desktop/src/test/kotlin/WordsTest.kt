package app.phazr
import app.phazr.data.*
import org.junit.*
import org.junit.Assert.*

class WordsTest {
    @After fun back() = Words.speak("en", "en")
    @Test fun everyTextHasEveryLanguage() { var n = 0; for (p in WordList.parts) for (l in p.lineSequence()) { val c = l.split('|'); assertEquals(l, 5, c.size); c.forEach { assertTrue(l, it.isNotBlank()); assertEquals(l, c[0].split("{}").size, it.split("{}").size) }; n++ }; assertTrue(n > 1000) }
    @Test fun itSpeaks() { Words.speak("es", "en"); for ((a, b) in listOf("Settings" to "Ajustes", "12 songs" to "12 canciones", "Added to Settings" to "Añadido a Settings", "Show Shortcuts" to "Mostrar Accesos directos", "2024 • 12 min left" to "2024 • Quedan 12 min", "1 h 5 min left" to "Quedan 1 h 5 min", "Canada" to "Canadá", "Skipped “Home”. This song can't be played" to "Se saltó “Home”. This song can't be played", "3:20" to "3:20", "Zebra Crossing" to "Zebra Crossing")) assertEquals(a, b, tr(a))
        Words.speak("de", "en"); assertEquals("Einstellungen", tr("Settings")); assertEquals("Kanada", tr("Canada")); assertEquals("Noch 5 Min.", tr("5 min left")) }
    @Test fun thePhoneDecidesWhenNothingIsChosen() { Words.speak(null, "fr-CA"); assertEquals("fr", Words.now); Words.speak(null, "vi"); assertEquals("Settings", tr("Settings")); Words.speak("pt", "fr"); assertEquals("Ajustes", tr("Settings")) }
}

package de.neuperti.studiostats

import de.neuperti.studiostats.data.EmojiSuggest
import org.junit.Assert.*
import org.junit.Test

class EmojiSuggestTest {
    @Test fun germanTitlesFindTheirTopic() {
        assertTrue(EmojiSuggest.suggest("Ist der digitale Euro die Zukunft?") in listOf("💶", "💰"))
        assertTrue(EmojiSuggest.suggest("KI und Klima") in listOf("🤖", "🌍"))
        assertEquals("#️⃣", EmojiSuggest.suggest("Wer hat den Hashtag erfunden?"))
        assertEquals("📍", EmojiSuggest.suggest("Deine Wetter-App weiß, wo du schläfst und wo dein Standort ist"))
    }

    @Test fun prefixMatchesCompoundsAndUmlauts() {
        assertEquals("🌍", EmojiSuggest.match("Der Klimawandel"))
        assertEquals("💶", EmojiSuggest.match("Eine neue Währung"))   // Währung folds to the same word as "waehrung"
        assertEquals("🔒", EmojiSuggest.match("Datenschutz im Alltag"))
    }

    @Test fun shortWordsMatchOnlyExactly() {
        assertEquals("🤖", EmojiSuggest.match("KI"))
        assertEquals("👶", EmojiSuggest.match("Kinder"))
    }

    @Test fun fillerWordsAreIgnoredAndUnknownTitlesGetTheBulb() {
        assertEquals(EmojiSuggest.FALLBACK, EmojiSuggest.match("Die der und das"))
        assertEquals(EmojiSuggest.FALLBACK, EmojiSuggest.suggest("Xyzzy plugh frobnitz"))
    }

    @Test fun shortTitlesGetNoSuggestion() {
        assertNull(EmojiSuggest.suggest("")); assertNull(EmojiSuggest.suggest("KI")); assertNull(EmojiSuggest.suggest("  a "))
        assertNotNull(EmojiSuggest.suggest("KI!"))
    }

    @Test fun tableIsSaneAndSuggestionsAreCached() {
        val e = EmojiSuggest.TABLE.map { it.first }
        assertEquals(e.size, e.toSet().size)
        assertTrue(e.size in 80..100)
        assertTrue(EmojiSuggest.TABLE.all { it.second.isNotBlank() })
        assertEquals(EmojiSuggest.suggest("Raumfahrt heute"), EmojiSuggest.suggest("  raumfahrt HEUTE "))
        assertEquals("🚀", EmojiSuggest.suggest("Raumfahrt heute"))
    }
}

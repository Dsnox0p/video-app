package com.dsnox.aurix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class I18nTest {
    private val rows = I18n.TABLE.lineSequence().filter { it.isNotBlank() }.toList()

    @Test fun fifteenLanguagesWithEnglishFirst() {
        assertEquals(15, I18n.languages.size)
        assertEquals("en", I18n.languages.first().code)
        assertEquals(15, I18n.languages.map { it.code }.toSet().size)
    }

    @Test fun everyRowHasOneTextForEveryLanguage() {
        rows.forEach { assertEquals(it, 15, it.split('|').size) }
        assertEquals(rows.size, I18n.rowCount())
    }

    @Test fun noEnglishTextIsListedTwiceOrLeftEmpty() {
        val keys = rows.map { it.substringBefore('|') }
        assertEquals(keys.size, keys.toSet().size)
        rows.forEach { line -> line.split('|').forEach { assertTrue(line, it.isNotBlank()) } }
    }

    @Test fun mainWordsAreTranslatedIntoEveryLanguage() {
        val tables = I18n.parse(I18n.TABLE)
        assertEquals(14, tables.size)
        for ((code, table) in tables) {
            // A few words are written the same in some languages; the rest of the table must differ.
            val changed = table.count { (english, other) -> english != other }
            assertTrue("$code changed only $changed", changed > table.size * 0.75)
            assertFalse(code, table["Settings"].isNullOrBlank())
        }
        assertEquals("सेटिंग्स", tables.getValue("hi")["Settings"])
        assertEquals("الإعدادات", tables.getValue("ar")["Settings"])
        assertNotEquals("Settings", tables.getValue("te")["Settings"])
    }

    @Test fun anUnknownTextStaysEnglish() {
        assertEquals("A sentence nobody translated", I18n.tr("A sentence nobody translated"))
    }
}

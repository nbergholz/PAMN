package com.ulpgc.tripping

import com.ulpgc.tripping.data.local.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

/** Unit tests for reading the stored or system language tag. */
class AppLanguageTest {

    @Test
    fun `known tags map to their language, with or without a region`() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en"))
        assertEquals(AppLanguage.SPANISH, AppLanguage.fromTag("es"))
        assertEquals(AppLanguage.SPANISH, AppLanguage.fromTag("es-ES"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("EN-gb"))
    }

    @Test
    fun `a list of tags uses the first one`() {
        // LocaleList.toLanguageTags() joins several tags with commas.
        assertEquals(AppLanguage.SPANISH, AppLanguage.fromTag("es-ES,en-US"))
    }

    @Test
    fun `nothing chosen or an unsupported tag means English, the default`() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.DEFAULT)
        assertEquals(AppLanguage.DEFAULT, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.DEFAULT, AppLanguage.fromTag(""))
        assertEquals(AppLanguage.DEFAULT, AppLanguage.fromTag("de"))
    }

    @Test
    fun `every language round-trips through its tag`() {
        AppLanguage.entries.forEach { assertEquals(it, AppLanguage.fromTag(it.tag)) }
    }
}

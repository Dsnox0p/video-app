package com.dsnox.aurix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteTest {
    @Test
    fun readsFirestoreValues() {
        val body = """{"name":"x","fields":{"telegram":{"stringValue":"https://t.me/nova"},
            "updateVersion":{"integerValue":"29"},"updateForce":{"booleanValue":true},
            "other":{"nullValue":null}}}"""
        val map = Remote.parse(body)
        assertEquals("https://t.me/nova", map["telegram"])
        assertEquals("29", map["updateVersion"])
        assertEquals("true", map["updateForce"])
        assertFalse(map.containsKey("other"))
    }

    @Test
    fun badBodyGivesNothing() {
        assertTrue(Remote.parse("not json").isEmpty())
        assertTrue(Remote.parse("{}").isEmpty())
    }

    @Test
    fun onlyWebLinksAreOpened() {
        assertTrue(Remote.isWeb("https://example.com"))
        assertFalse(Remote.isWeb("javascript:alert(1)"))
        assertFalse(Remote.isWeb("intent://x"))
        assertFalse(Remote.isWeb(""))
    }

    @Test
    fun timestampsAreUtc() {
        assertEquals("1970-01-01T00:00:00Z", Backend.iso(0))
        assertEquals("2026-12-19T09:00:00Z", Backend.iso(1_797_670_800_000L))
    }
}

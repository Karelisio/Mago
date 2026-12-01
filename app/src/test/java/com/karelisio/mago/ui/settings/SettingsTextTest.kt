package com.karelisio.mago.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTextTest {
    @Test
    fun leaveMessageMentionsLostChangesAndPrivateLists() {
        val none = leaveMessage(0)
        assertTrue(none.startsWith("Tes listes privées"))
        assertTrue(leaveMessage(1).startsWith("1 modification non synchronisée sera perdue"))
        assertTrue(leaveMessage(3).startsWith("3 modifications non synchronisées seront perdues"))
        assertTrue(leaveMessage(3).contains("listes privées ne seront plus accessibles"))
    }

    @Test
    fun codeGroupedByThree() {
        assertEquals("123 456", groupCode("123456"))
        assertEquals("12345", groupCode("12345"))
    }
}

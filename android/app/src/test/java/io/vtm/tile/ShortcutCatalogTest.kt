package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class ShortcutCatalogTest {
    @Test fun catalogueFollowsUsRowsWithPairedBracketsAndActionsLast() {
        val expected=listOf("Esc")+(1..12).map{"F$it"}+
            "`~!@#\$%^&*()-_=+".map{it.toString()}+listOf("Tab")+
            "[]{}\\|;:'\"".map{it.toString()}+listOf("Enter","Shift")+
            ",.<>/?".map{it.toString()}+listOf("Ctrl","Alt","␣","⌫","Ins","Home","PgUp","⌦","End","PgDn","↑","←","↓","→","断开","粘贴","触摸板","键盘")
        assertEquals(66,ShortcutKeys.all.size)
        assertEquals(expected,ShortcutKeys.all.map{it.label})
        for(pair in listOf("()","[]","{}","<>")) {
            val first=ShortcutKeys.all.indexOfFirst{it.text==pair[0].toString()}
            assertEquals(pair[1].toString(),ShortcutKeys.all[first+1].text)
        }
        assertEquals(listOf("disconnect","paste","trackpad","keyboard"),ShortcutKeys.all.takeLast(4).map{it.id})
    }
    @Test fun all32PunctuationCharactersRemainAlongsideSpaceAndBackspace() {
        val expected=(33..126).map{it.toChar()}.filter{!it.isLetterOrDigit()}.toSet()
        val punctuation=ShortcutKeys.all.filter{it.isTextInput && it.text.length==1 && it.text[0] in expected}
        assertEquals(32,expected.size)
        assertEquals(expected,punctuation.map{it.text.single()}.toSet())
        assertEquals(32,punctuation.size)
        assertTrue("space" in ShortcutKeys.byId)
        assertTrue("backspace" in ShortcutKeys.byId)
        assertEquals(ShortcutKeys.all.size,ShortcutKeys.all.map{it.id}.toSet().size)
    }
    @Test fun existingIdsAndLayoutsRemainCompatible() {
        val insert=ShortcutKeys.byId.getValue("insert")
        assertEquals(45,insert.vk);assertEquals(74,insert.keyId)
        assertEquals("Insert",insert.accessibleLabel);assertTrue(insert.repeats());assertFalse(insert.isTextInput)
        val trackpad=ShortcutKeys.byId.getValue("trackpad")
        assertFalse(trackpad.repeats());assertFalse(trackpad.isTextInput)
        assertEquals("切换触摸板模式",trackpad.accessibleLabel)
        val customized=KeyLayout(rows=listOf(listOf("trackpad","keyboard")))
        assertEquals(customized,KeyLayout.decode(customized.encode()))
        assertFalse(KeyLayout.defaultRows.flatten().contains("trackpad"))
        for((id,text) in listOf("slash" to "/","minus" to "-","pipe" to "|"))assertEquals(text,ShortcutKeys.byId.getValue(id).text)
        val layout=KeyLayout(rows=listOf(listOf("keyboard","paste","disconnect","slash","minus","pipe")))
        assertEquals(layout,KeyLayout.decode(layout.encode()))
        assertEquals("键盘",ShortcutKeys.byId.getValue("keyboard").accessibleLabel)
        assertEquals("粘贴",ShortcutKeys.byId.getValue("paste").accessibleLabel)
        assertEquals("断开",ShortcutKeys.byId.getValue("disconnect").accessibleLabel)
    }
    @Test fun resetRateUsesTheSameDefaultAsNewSettings() {
        val draft=WorkspaceSettingsValue(repeatHz=27)
        assertEquals(WorkspaceSettingsValue().repeatHz,draft.copy(repeatHz=DEFAULT_REPEAT_HZ).repeatHz)
        assertEquals(27,draft.repeatHz)
    }
}

package io.vtm.tile

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test

class ShortcutInputMappingTest {
    @Test fun insertIsANamedKeyAndCannotFallThroughToEmptyText() {
        val insert=ShortcutKeys.byId.getValue("insert")
        assertEquals(KeyEvent.KEYCODE_INSERT,shortcutAndroidKeyCode(insert.vk))
        assertEquals(74,insert.keyId)
        assertFalse(insert.isTextInput)
    }

    @Test fun everyNamedCatalogueKeyHasAnAndroidDispatchCode() {
        ShortcutKeys.all.filter{it.vk!=0}.forEach{key->assertNotNull(key.id,shortcutAndroidKeyCode(key.vk))}
        assertEquals(KeyEvent.KEYCODE_DEL,shortcutAndroidKeyCode(8))
        assertEquals(KeyEvent.KEYCODE_FORWARD_DEL,shortcutAndroidKeyCode(46))
        assertNull(shortcutAndroidKeyCode(0))
    }

    @Test fun spaceAndBackspaceRetainTheirDistinctInputAndRepeatBehavior() {
        val space=ShortcutKeys.byId.getValue("space")
        assertEquals(KeyEvent.KEYCODE_SPACE,shortcutAndroidKeyCode(space.vk))
        assertEquals(20,space.keyId)
        assertEquals(" ",space.text)
        assertEquals(32,DirectKeys.virtual(space.text.single().code))
        assertEquals(" ",DirectKeys.control(32,0))
        assertEquals("\u0000",DirectKeys.control(32,1))
        val backspace=ShortcutKeys.byId.getValue("backspace")
        assertEquals(KeyEvent.KEYCODE_DEL,shortcutAndroidKeyCode(backspace.vk))
        assertEquals(22,backspace.keyId)
        assertEquals("\b",DirectKeys.namedText(backspace.vk,0))
        assertEquals("\u007f",DirectKeys.namedText(backspace.vk,1))
        assertNotEquals(ShortcutKeys.byId.getValue("delete").vk,backspace.vk)
        for(key in listOf(space,backspace)) {
            assertTrue(key.repeats())
            assertFalse(key.isTextInput)
            assertEquals(if(key.id=="space")"空格" else "回退",key.accessibleLabel)
        }
        val saved=KeyLayout(rows=listOf(listOf("space","backspace","delete")))
        assertEquals(saved,KeyLayout.decode(saved.encode()))
    }
}

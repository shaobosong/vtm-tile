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
}

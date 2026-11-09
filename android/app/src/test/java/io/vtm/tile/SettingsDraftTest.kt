package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsDraftTest {
    @Test fun wholeRowMovementSharesOneOrderingOperationAndPreservesDraftSnapshot() {
        val original=EditableLayout(KeyLayout(rows=listOf(listOf("esc"),listOf("tab"),listOf("ctrl","ctrl"))))
        val (a,b,c)=original.rows
        assertEquals(listOf(b,a,c),original.moveRowDown(a.id).rows)
        assertEquals(original,original.moveRowDown(c.id))
        assertEquals(original,original.moveRowDown("missing"))
        assertEquals(listOf(c,a,b),original.moveRow(c.id,a.id).rows)
        assertEquals(listOf(a,c,b),original.moveRow(b.id,null).rows)
        assertEquals(original,original.moveRow(b.id,b.id))
        assertEquals(original,original.moveRow(a.id,"missing"))
        val draft=original.moveRow(c.id,a.id).moveRowDown(c.id)
        assertEquals(listOf(a,c,b),draft.rows)
        assertEquals(listOf(a,b,c),original.rows)
        assertEquals(c.keys.map{it.id},draft.rows[1].keys.map{it.id})
    }
    @Test fun movingAWholeRowUpPreservesItsKeysAndIdentity() {
        val original=EditableLayout(KeyLayout(rows=listOf(listOf("esc"),listOf("ctrl","tab"))))
        val edited=original.moveRowUp(original.rows[1].id)
        assertEquals(original.rows[1],edited.rows[0])
        assertEquals(listOf(listOf("ctrl","tab"),listOf("esc")),edited.export(false).rows)
        assertEquals(original,original.moveRowUp(original.rows[0].id))
        assertEquals(original,original.moveRowUp("missing"))
    }
    @Test fun wholePageDraftDoesNotMutateAppliedSettings() {
        val applied=WorkspaceSettingsValue()
        val layout=EditableLayout(applied.layout)
        val changed=layout.replace(layout.rows[0].keys[0].id,"f12")
        val draft=applied.copy(theme="dark",font=20f,repeatHz=25,layout=changed.export(true))
        assertEquals("system",applied.theme);assertEquals(12f,applied.font);assertEquals(10,applied.repeatHz)
        assertEquals("esc",applied.layout.rows[0][0]);assertEquals("f12",draft.layout.rows[0][0])
    }
    @Test fun duplicateKeysHaveIndependentStableIdentitiesAcrossReplacementAndMoves() {
        val original=EditableLayout(KeyLayout(rows=listOf(listOf("ctrl","ctrl"),emptyList())))
        val first=original.rows[0].keys[0];val second=original.rows[0].keys[1]
        assertNotEquals(first.id,second.id)
        val edited=original.replace(first.id,"tab").move(first.id,original.rows[1].id,null)
        assertEquals(listOf("ctrl"),edited.export(false).rows[0]);assertEquals(listOf("tab"),edited.export(false).rows[1])
        assertEquals(first.id,edited.rows[1].keys.single().id)
        assertEquals(listOf("ctrl","ctrl"),original.export(false).rows[0])
    }
    @Test fun insertionBeforeAnotherKeyAndCanceledDraftKeepOriginalOrder() {
        val original=EditableLayout(KeyLayout(rows=listOf(listOf("left","right","enter"))))
        val keys=original.rows[0].keys
        val moved=original.move(keys[2].id,original.rows[0].id,keys[0].id)
        assertEquals(listOf("enter","left","right"),moved.export(false).rows[0])
        assertEquals(listOf("left","right","enter"),original.export(false).rows[0])
    }
    @Test fun repeatUsesSelectedFrequencyAndStopsWithoutCatchupAfterCancel()=runTest {
        for(hz in listOf(5,10)) {
            var count=0
            val job=launch{repeatShortcut(hz){count++}}
            runCurrent();advanceTimeBy(1000)
            assertEquals(hz,count)
            job.cancel();runCurrent();advanceTimeBy(1000)
            assertEquals(hz,count)
        }
    }
    @Test fun onlyInputKeysRepeat() {
        for(id in listOf("ctrl","alt","shift","keyboard","paste","disconnect"))assertFalse(ShortcutKeys.byId.getValue(id).repeats())
        for(id in listOf("left","f12","delete","backspace","slash"))assertTrue(ShortcutKeys.byId.getValue(id).repeats())
    }
}

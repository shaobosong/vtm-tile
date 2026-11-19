package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsHistoryTest {
    @Test fun anchorMaskDraftHasIndependentColorTransparencyAndUndoHistory() {
        val original=WorkspaceSettingsValue()
        assertEquals(com.termux.view.AnchorMaskStyle.DEFAULT_COLOR,original.terminalAnchorMaskColor)
        assertEquals(75,original.terminalAnchorMaskTransparencyPercent)
        val h=SettingsDraftHistory(original)
        h.edit{it.copy(terminalAnchorMaskColor=0xffffd54f.toInt())}
        val token=h.begin()
        h.preview(token){it.copy(terminalAnchorMaskTransparencyPercent=20)};h.commit(token)
        assertEquals(original.background,h.current.background)
        h.undo();assertEquals(75,h.current.terminalAnchorMaskTransparencyPercent)
        h.undo();assertEquals(original,h.finish())
        h.redo();h.redo()
        h.edit{it.copy(terminalInputMode=TerminalInputMode.TRACKPAD,terminalLongPressMode=TerminalLongPressMode.DIRECT)}
        val reopened=SettingsDraftHistory(h.finish())
        assertEquals(0xffffd54f.toInt(),reopened.current.terminalAnchorMaskColor)
        assertEquals(20,reopened.current.value.terminalAnchorMaskTransparencyPercent)
        assertEquals(original.background,reopened.current.background)
    }

    @Test fun longPressModeIsADefaultedPersistentUndoableDraft() {
        assertEquals(TerminalLongPressMode.DIRECT,TerminalLongPressMode.decode(null))
        assertEquals(TerminalLongPressMode.DIRECT,TerminalLongPressMode.decode("unknown"))
        assertEquals(TerminalLongPressMode.ANCHORED,TerminalLongPressMode.decode("anchored"))
        val initial=WorkspaceSettingsValue(terminalGestureDrag=true)
        val h=SettingsDraftHistory(initial)
        h.edit{it.copy(terminalLongPressMode=TerminalLongPressMode.ANCHORED)}
        assertEquals(TerminalLongPressMode.ANCHORED,h.current.value.terminalLongPressMode)
        h.undo();assertEquals(initial,h.current.value)
        h.redo();assertEquals(TerminalLongPressMode.ANCHORED,h.finish().terminalLongPressMode)
        h.edit{it.copy(terminalInputMode=TerminalInputMode.TRACKPAD,terminalGestureDrag=false)}
        val reopened=SettingsDraftHistory(h.finish())
        assertEquals(TerminalLongPressMode.ANCHORED,reopened.current.terminalLongPressMode)
        assertFalse(reopened.canUndo)
    }

    @Test fun selectionBoundariesSurviveDraftHistoryModeChangesAndReset() {
        val saved=WorkspaceSettingsValue(terminalSelectionExtraDelimiters="/:")
        val history=SettingsDraftHistory(saved)
        history.edit{it.copy(terminalSelectionExtraDelimiters="😀.")}
        assertEquals("/:",saved.terminalSelectionExtraDelimiters)
        history.undo();assertEquals("/:",history.current.terminalSelectionExtraDelimiters)
        history.redo();assertEquals("😀.",history.current.value.terminalSelectionExtraDelimiters)
        history.edit{it.copy(terminalGestureDrag=true,terminalInputMode=TerminalInputMode.TRACKPAD)}
        assertEquals("😀.",history.finish().terminalSelectionExtraDelimiters)
        history.edit{it.copy(terminalSelectionExtraDelimiters="")}
        assertEquals("",history.finish().terminalSelectionExtraDelimiters)
        history.undo();assertEquals("😀.",history.finish().terminalSelectionExtraDelimiters)
        assertEquals("",WorkspaceSettingsValue().terminalSelectionExtraDelimiters)
    }
    @Test fun multiTapToleranceParticipatesInDraftTransactionsAndModeSwitchesRetainIt() {
        val saved=WorkspaceSettingsValue(terminalMultiTapExpansionDp=3)
        val history=SettingsDraftHistory(saved)
        val token=history.begin()
        history.preview(token){it.copy(terminalMultiTapExpansionDp=1)}
        history.commit(token)
        assertEquals(1,history.current.value.terminalMultiTapExpansionDp)
        assertEquals(3,saved.terminalMultiTapExpansionDp)
        history.undo();assertEquals(3,history.current.terminalMultiTapExpansionDp)
        history.redo();assertEquals(1,history.current.terminalMultiTapExpansionDp)
        history.edit{it.copy(terminalInputMode=TerminalInputMode.TRACKPAD)}
        assertEquals(1,history.finish().terminalMultiTapExpansionDp)
        assertEquals(0,WorkspaceSettingsValue().terminalMultiTapExpansionDp)
    }
    @Test fun batchAdditionsKeepSelectionOrderAndUndoAsOneStep() {
        val saved=WorkspaceSettingsValue(layout=KeyLayout(rows=listOf(listOf("esc","ctrl"))))
        val history=SettingsDraftHistory(saved)
        val row=history.current.editor.rows.single().id
        history.edit{snapshot->snapshot.copy(editor=listOf("ctrl","disconnect","insert").fold(snapshot.editor){layout,id->layout.add(row,id)})}
        assertEquals(listOf("esc","ctrl","ctrl","disconnect","insert"),history.current.value.layout.rows.single())
        val identities=history.current.editor.rows.single().keys.map{it.id}
        assertEquals(5,identities.toSet().size)
        assertEquals(listOf("esc","ctrl"),saved.layout.rows.single())
        history.undo()
        assertEquals(listOf("esc","ctrl"),history.current.value.layout.rows.single());assertFalse(history.canUndo)
        history.redo()
        assertEquals(identities,history.current.editor.rows.single().keys.map{it.id})
        assertEquals(listOf("esc","ctrl"),SettingsDraftHistory(saved).finish().layout.rows.single())
        assertEquals(listOf("esc","ctrl","ctrl","disconnect","insert"),history.finish().layout.rows.single())
    }
    @Test fun confirmingTheCurrentReplacementDoesNotCreateAnUndoStep() {
        val saved=WorkspaceSettingsValue(layout=KeyLayout(rows=listOf(listOf("esc","tab"))))
        val history=SettingsDraftHistory(saved)
        val entry=history.current.editor.rows.single().keys.first()
        history.edit{it.copy(editor=it.editor.replace(entry.id,"esc"))}
        assertFalse(history.canUndo)
        assertEquals(saved,history.finish())
        assertEquals(entry,history.current.editor.rows.single().keys.first())
    }
    @Test fun inputModeIsAnUndoableDraftAndUnknownStoredValuesRemainDirect() {
        val saved=WorkspaceSettingsValue(terminalGestureDrag=true)
        val h=SettingsDraftHistory(saved)
        assertEquals(TerminalInputMode.DIRECT,saved.terminalInputMode)
        h.edit{it.copy(terminalInputMode=TerminalInputMode.TRACKPAD)}
        assertEquals(TerminalInputMode.TRACKPAD,h.current.value.terminalInputMode)
        h.undo();assertEquals(TerminalInputMode.DIRECT,h.current.terminalInputMode)
        h.redo();assertEquals(TerminalInputMode.TRACKPAD,h.finish().terminalInputMode)
        assertTrue(h.finish().terminalGestureDrag)
        assertEquals(TerminalInputMode.DIRECT,SettingsDraftHistory(saved).finish().terminalInputMode)
        assertEquals(TerminalInputMode.DIRECT,TerminalInputMode.decode("future"))
        assertEquals(TerminalInputMode.DIRECT,TerminalInputMode.decode(null))
        for(mode in TerminalInputMode.entries)assertEquals(mode,TerminalInputMode.decode(mode.storedValue))
    }
    @Test fun screenAwakeIsAnUndoableDraftUntilSaved() {
        val saved=WorkspaceSettingsValue();val history=SettingsDraftHistory(saved)
        assertFalse(saved.keepScreenOn)
        history.edit{it.copy(keepScreenOn=true)}
        assertTrue(history.current.value.keepScreenOn)
        assertFalse(saved.keepScreenOn)
        history.undo();assertFalse(history.current.keepScreenOn)
        history.redo();assertTrue(history.finish().keepScreenOn)
        assertFalse(SettingsDraftHistory(saved).finish().keepScreenOn)
    }
    @Test fun gestureDragIsAnUndoableDraftUntilSaved() {
        val saved=WorkspaceSettingsValue();val h=SettingsDraftHistory(saved)
        assertFalse(saved.terminalGestureDrag)
        h.edit{it.copy(terminalGestureDrag=true)};assertTrue(h.current.value.terminalGestureDrag)
        h.undo();assertFalse(h.current.terminalGestureDrag)
        h.redo();assertTrue(h.finish().terminalGestureDrag)
        assertFalse(SettingsDraftHistory(saved).finish().terminalGestureDrag)
    }
    @Test fun keepAliveIsADraftUntilSavedAndSupportsUndoRedo() {
        val saved=WorkspaceSettingsValue()
        val history=SettingsDraftHistory(saved)
        assertFalse(saved.keepAlive)
        history.edit{it.copy(keepAlive=true)}
        assertTrue(history.current.value.keepAlive)
        assertFalse(saved.keepAlive)
        history.undo();assertFalse(history.current.keepAlive)
        history.redo();assertTrue(history.current.keepAlive)
        assertTrue(history.finish().keepAlive)
        assertFalse(SettingsDraftHistory(saved).finish().keepAlive)
    }
    @Test fun undoRedoRestoresEverySettingAndStableLayoutIdentities() {
        val h=SettingsDraftHistory(WorkspaceSettingsValue())
        val original=h.current
        val id=original.editor.rows[0].keys[0].id
        h.edit{it.copy(theme="dark",font=20f,repeatHz=25,scroll=true,editor=it.editor.replace(id,"f12"))}
        val edited=h.current
        h.undo();assertEquals(original,h.current);assertFalse(h.canUndo);assertTrue(h.canRedo)
        h.redo();assertEquals(edited,h.current);assertFalse(h.canRedo)
        assertEquals(id,h.current.editor.rows[0].keys[0].id)
    }
    @Test fun aGestureCommitsOneStepAndCancelDoesNotDestroyRedo() {
        val h=SettingsDraftHistory(WorkspaceSettingsValue())
        val original=h.current
        val token=h.begin();for(size in 13..20)h.preview(token){it.copy(font=size.toFloat())}
        assertTrue(h.canUndo);h.commit();assertTrue(h.canUndo)
        h.undo();assertEquals(original,h.current);assertFalse(h.canUndo)
        val cancelToken=h.begin();h.preview(cancelToken){it.copy(repeatHz=30)};h.cancel()
        assertEquals(original,h.current);assertTrue(h.canRedo)
        h.redo();assertEquals(20f,h.current.font)
    }
    @Test fun noOpResetRetainsIdsAndRedoButNewEditClearsRedo() {
        val h=SettingsDraftHistory(WorkspaceSettingsValue())
        val original=h.current
        h.edit{it.copy(font=18f)};h.undo()
        h.edit{it.copy(editor=EditableLayout(KeyLayout()))}
        assertEquals(original,h.current);assertTrue(h.canRedo)
        val token=h.begin();h.preview(token){it.copy(font=14f)};h.preview(token){it.copy(font=12f)};h.commit()
        assertEquals(original,h.current);assertTrue(h.canRedo)
        h.edit{it.copy(theme="light")};assertFalse(h.canRedo)
    }
    @Test fun rowAndKeyMovementAreOneTransactionAndNewPageHasNoHistory() {
        val h=SettingsDraftHistory(WorkspaceSettingsValue())
        val original=h.current
        val token=h.begin()
        val row=h.current.editor.rows.last().id
        h.preview(token){it.copy(editor=it.editor.moveRow(row,it.editor.rows.first().id))}
        h.preview(token){it.copy(editor=it.editor.moveRowDown(row))}
        h.cancel();assertEquals(original,h.current);assertFalse(h.canUndo)
        val addToken=h.begin()
        h.preview(addToken){it.copy(editor=it.editor.add(row,"insert"))}
        h.commit();h.undo();assertEquals(original,h.current)
        val reopened=SettingsDraftHistory(h.current.value)
        assertFalse(reopened.canUndo);assertFalse(reopened.canRedo)
    }
    @Test fun availabilityDoesNotBlinkWhenAnUnchangedGestureStartsOrEnds() {
        val h=SettingsDraftHistory(WorkspaceSettingsValue())
        h.edit{it.copy(theme="dark")}
        val token=h.begin()
        assertTrue(h.canUndo);assertFalse(h.canRedo)
        h.commit(token)
        assertTrue(h.canUndo)
        h.undo()
        val redoToken=h.begin()
        assertTrue(h.canRedo)
        h.commit(redoToken)
        assertTrue(h.canRedo)
    }
    @Test fun undoAndSaveInvalidateLateGestureFrames() {
        val h=SettingsDraftHistory(WorkspaceSettingsValue())
        val undoToken=h.begin()
        h.preview(undoToken){it.copy(font=22f)}
        h.undo()
        h.preview(undoToken){it.copy(font=24f)}
        h.commit(undoToken)
        assertEquals(12f,h.current.font);assertTrue(h.canRedo)
        val saveToken=h.begin()
        h.preview(saveToken){it.copy(font=18f)}
        assertEquals(18f,h.finish().font)
        val nextToken=h.begin()
        h.preview(saveToken){it.copy(font=24f)}
        h.cancel(saveToken)
        assertTrue(h.isActive(nextToken));assertEquals(18f,h.current.font)
        h.cancel(nextToken)
        h.undo();assertEquals(12f,h.current.font)
    }
    @Test fun heldHistoryStopsAtBoundaryAndUsesTheRateFromPressStart()=runTest {
        val h=SettingsDraftHistory(WorkspaceSettingsValue())
        h.edit{it.copy(theme="dark")}
        h.edit{it.copy(repeatHz=1)}
        h.edit{it.copy(repeatHz=20)}
        var undoCount=0
        val job=launch{repeatAction(h.current.repeatHz,{h.canUndo}){h.undo();undoCount++}}
        runCurrent();assertEquals(1,undoCount);assertEquals(1,h.current.repeatHz)
        advanceTimeBy(49);runCurrent();assertEquals(1,undoCount)
        advanceTimeBy(1);runCurrent();assertEquals(2,undoCount)
        advanceTimeBy(50);runCurrent();assertEquals(3,undoCount);assertTrue(job.isCompleted)
        assertFalse(h.canUndo);assertTrue(h.canRedo)
        advanceTimeBy(2000);assertEquals(3,undoCount)
        var redoCount=0
        val redo=launch{repeatAction(20,{h.canRedo}){h.redo();redoCount++}}
        runCurrent();advanceTimeBy(100);runCurrent()
        assertEquals(3,redoCount);assertTrue(redo.isCompleted);assertFalse(h.canRedo)
    }
    @Test fun canceledHeldHistoryDoesNotApplyMoreSteps()=runTest {
        val h=SettingsDraftHistory(WorkspaceSettingsValue())
        h.edit{it.copy(font=14f)};h.edit{it.copy(font=16f)}
        val job=launch{repeatAction(10,{h.canUndo},h::undo)}
        runCurrent();assertEquals(14f,h.current.font)
        job.cancel();runCurrent();advanceTimeBy(2000)
        assertEquals(14f,h.current.font);assertTrue(h.canUndo)
    }
    @Test fun previewFinishesThenWaitsOneSecondBeforeRestarting()=runTest {
        var frame=RepeatPreviewFrame()
        val job=launch{cycleRepeatPreview(10){frame=it}}
        runCurrent();advanceTimeBy(2400);runCurrent()
        assertEquals(24,frame.sample.length)
        val full=frame
        advanceTimeBy(999);assertEquals(full,frame)
        advanceTimeBy(1);runCurrent();assertEquals("",frame.sample)
        advanceTimeBy(100);runCurrent();assertEquals("A",frame.sample)
        job.cancel();runCurrent();val stopped=frame
        advanceTimeBy(2000);assertEquals(stopped,frame)
    }
}

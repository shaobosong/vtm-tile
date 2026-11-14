package io.vtm.tile

import android.content.Context
import android.content.res.Configuration
import android.view.ViewGroup
import android.view.MotionEvent
import android.view.KeyEvent
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Real window and IME interaction only: no session, PTY, network, or workspace process. */
class KeyboardFocusTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
    private lateinit var view:TerminalView
    private lateinit var otherInput:EditText
    private val workspaceActive=mutableStateOf(true)
    private val dialog=mutableStateOf("")
    private val keyboardState=WorkspaceKeyboardState()
    private val modifiers=Modifiers()

    private fun mount(includeKeyboardShortcut:Boolean=true,workspaceReady:()->Boolean={true}) {
        compose.setContent {
            MaterialTheme {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                val available=(maxHeight-48.dp-81.dp).coerceAtLeast(0.dp)
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                        WorkspaceActionsMenu(onToggleKeyboard={view.toggleKeyboard()},onPaste={},onSettings={dialog.value="settings"},onDetails={dialog.value="details"},onDisconnect={})
                    }
                    if(workspaceActive.value) AndroidView(factory={context ->
                        LinearLayout(context).apply {
                            orientation=LinearLayout.VERTICAL
                            view=TerminalView(context,keyboardState,workspaceReady).also{it.modifierState=modifiers}
                            otherInput=EditText(context)
                            addView(view,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f))
                            addView(otherInput,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT))
                        }
                    },update={view.setInteractionAllowed(dialog.value.isEmpty())},modifier=Modifier.weight(1f).fillMaxWidth())
                    val layout=KeyLayout().let {if(includeKeyboardShortcut)it else it.copy(rows=it.rows.map{row->row.filter{key->key!="keyboard"}})}
                    ShortcutBar(layout,modifiers,onKey={if(it.id=="keyboard")view.toggleKeyboard()},keyboardPanelActive=keyboardState.mode==WorkspaceInputMode.VTM,onKeyboardHold={view.showVtmKeys()})
                    WorkspaceInputDock(keyboardState,available,workspaceActive.value,dialog.value.isEmpty(),modifiers,10,{if(it.id=="keyboard")view.toggleKeyboard()})
                }}
                when(dialog.value) {
                    "details"->AlertDialog(onDismissRequest={dialog.value=""},title={Text("连接详情")},text={Text("test@example.test")},confirmButton={TextButton(onClick={dialog.value=""}){Text("完成")}})
                    "settings"->WorkspaceSettings(WorkspaceSettingsValue(),{},onDismiss={dialog.value=""})
                }
            }
        }
        compose.waitUntil(5000){compose.runOnIdle{view.isAttachedToWindow && view.hasWindowFocus()}}
    }

    @Test fun terminalCanRegainTouchFocusWithoutStartingSession() {
        mount()
        compose.runOnIdle {
            assertTrue(view.terminal.isFocusable)
            assertTrue(view.terminal.isFocusableInTouchMode)
            assertFalse(view.isFocusable)
            assertTrue(otherInput.requestFocusFromTouch())
            assertFalse(view.terminal.hasFocus())
            assertTrue(view.terminal.requestFocus())
            assertTrue(view.terminal.isFocused)
            assertFalse(view.isFocused)
            assertNull(view.terminal.mTermSession)
        }
    }

    private fun imeVisible()=compose.runOnIdle {
        ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime())==true
    }

    @Test fun vtmReplacesImeAndBackHidesItWhileTheMenuRestoresIme() {
        mount()
        requireSoftwareImeAndHide()
        try {
            for(shown in listOf(false,true)) {
                if(shown){compose.onNodeWithContentDescription("键盘").performClick();compose.waitUntil(5000){imeVisible()}}
                compose.onNodeWithContentDescription("键盘").performTouchInput{longClick()}
                compose.waitUntil(5000){!imeVisible()}
                compose.onNodeWithTag("vtm-key-panel").assertIsDisplayed()
                compose.runOnIdle {
                    assertTrue(view.terminal.hasWindowFocus())
                    assertEquals(WorkspaceInputMode.VTM,view.keyboardState.mode)
                    assertNull(view.terminal.onCreateInputConnection(EditorInfo()))
                    view.terminal.onKeyPreIme(KeyEvent.KEYCODE_BACK,KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK))
                    view.terminal.onKeyPreIme(KeyEvent.KEYCODE_BACK,KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK))
                }
                compose.onNodeWithTag("vtm-key-panel").assertDoesNotExist()
                assertImeRemains(false)
                compose.onNodeWithContentDescription("键盘").performTouchInput{longClick()}
                compose.onNodeWithContentDescription("更多操作").performClick()
                compose.onNodeWithText("切换键盘").performClick()
                compose.waitUntil(5000){imeVisible()}
                compose.onNodeWithTag("vtm-key-panel").assertDoesNotExist()
                compose.runOnIdle{assertEquals(WorkspaceInputMode.IME,keyboardState.mode)}
                compose.onNodeWithContentDescription("键盘").performClick()
                compose.waitUntil(5000){!imeVisible()}
            }
            compose.runOnIdle {
                view.terminal.onKeyPreIme(KeyEvent.KEYCODE_BACK,KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK))
                assertFalse(view.keyboardState.shown)
            }
            compose.waitUntil(5000){!imeVisible()}
        } finally {compose.runOnIdle{view.keyboardState.hide()}}
    }

    private fun requireSoftwareImeAndHide() {
        compose.runOnIdle {
            val context=view.context
            val imm=context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            assumeTrue("Requires a software IME",imm.enabledInputMethodList.isNotEmpty())
            assumeTrue("Hardware keyboards can suppress the software IME",context.resources.configuration.keyboard==Configuration.KEYBOARD_NOKEYS)
            imm.hideSoftInputFromWindow(view.windowToken,0)
        }
        compose.waitUntil(5000){!imeVisible()}
    }

    private fun assertImeRemains(visible:Boolean) {
        // Allow window focus, posted IME requests and animations to settle.
        val start=android.os.SystemClock.uptimeMillis()
        compose.waitUntil(2000){android.os.SystemClock.uptimeMillis()-start>=500}
        assertEquals(visible,imeVisible())
    }

    @Test fun allOverlayDismissalsPreserveTheUsersState() {
        mount(includeKeyboardShortcut=false)
        requireSoftwareImeAndHide()
        fun choose(action:String) {
            compose.onNodeWithContentDescription("更多操作").performClick()
            compose.onNodeWithText(action).performClick()
        }
        try {
            for(shown in listOf(false,true)) {
                if(shown) {choose("切换键盘");compose.waitUntil(5000){imeVisible()}}
                choose("连接详情")
                compose.onNodeWithText("完成").performClick()
                assertImeRemains(shown)
                compose.onNodeWithContentDescription("更多操作").performClick()
                val position=compose.runOnIdle {IntArray(2).also {view.getLocationOnScreen(it)}}
                val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                val now=android.os.SystemClock.uptimeMillis()
                for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
                    val event=MotionEvent.obtain(now,now,action,(position[0]+5).toFloat(),(position[1]+5).toFloat(),0)
                    try {instrumentation.sendPointerSync(event)} finally {event.recycle()}
                }
                compose.waitForIdle()
                compose.onNodeWithText("切换键盘").assertDoesNotExist()
                assertImeRemains(shown)
                choose("设置")
                compose.onNodeWithText("取消").performClick()
                assertImeRemains(shown)
                compose.runOnIdle{assertEquals(shown,view.keyboardState.shown)}
            }
        } finally {compose.runOnIdle{view.keyboardState.hide()}}
    }

    @Test fun workspaceWindowPolicyRestoresFormPolicyOnExit() {
        val previous=compose.activity.window.attributes.softInputMode
        mount()
        compose.runOnIdle {
            val mode=compose.activity.window.attributes.softInputMode
            assertEquals(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN,mode and WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE)
            assertEquals(previous and WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE.inv(),mode and WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE.inv())
            workspaceActive.value=false
        }
        compose.runOnIdle{assertEquals(previous,compose.activity.window.attributes.softInputMode)}
    }

    @Test fun inputConnectionIsGatedAndBackRecordsUserDismissal() {
        mount()
        compose.runOnIdle {
            assertFalse(view.terminal.onCheckIsTextEditor())
            assertNull(view.terminal.onCreateInputConnection(EditorInfo()))
            view.toggleKeyboard()
            assertTrue(view.terminal.onCheckIsTextEditor())
            assertNotNull(view.terminal.onCreateInputConnection(EditorInfo()))
            assertTrue(view.terminal.onKeyPreIme(KeyEvent.KEYCODE_BACK,KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK)))
            assertTrue(view.terminal.onKeyPreIme(KeyEvent.KEYCODE_BACK,KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK)))
            assertFalse(view.keyboardState.shown)
            assertNull(view.terminal.onCreateInputConnection(EditorInfo()))
            view.onWindowFocusChanged(false);view.onWindowFocusChanged(true)
            assertFalse(view.keyboardState.shown)
        }
    }

    @Test fun tapsAndFocusChangesDoNotShowOrHideIme() {
        mount()
        requireSoftwareImeAndHide()
        fun tapAndMoveFocus()=compose.runOnIdle {
            assertTrue(otherInput.requestFocusFromTouch())
            assertTrue(view.terminal.requestFocus())
            val now=android.os.SystemClock.uptimeMillis()
            val tap=MotionEvent.obtain(now,now,MotionEvent.ACTION_UP,10f,10f,0)
            // Exercise the Termux tap callback without binding a live terminal session.
            try {view.terminal.mClient.onSingleTapUp(tap)} finally {tap.recycle()}
            view.onWindowFocusChanged(false)
            view.onWindowFocusChanged(true)
            assertNull(view.terminal.mTermSession)
        }
        try {
            tapAndMoveFocus()
            assertImeRemains(false)
            compose.onNodeWithContentDescription("键盘").performClick()
            compose.waitUntil(5000){imeVisible()}
            tapAndMoveFocus()
            assertImeRemains(true)
        } finally {
            compose.runOnIdle{(view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(view.windowToken,0)}
        }
    }

    @Test fun fixedMenuTogglesWithoutKeyboardShortcutAndDetachCancelsPendingShow() {
        mount(includeKeyboardShortcut=false)
        requireSoftwareImeAndHide()
        compose.onNodeWithContentDescription("键盘").assertDoesNotExist()
        fun toggleFromMenu() {
            compose.onNodeWithContentDescription("更多操作").performClick()
            compose.onNodeWithText("切换键盘").performClick()
        }
        try {
            toggleFromMenu()
            compose.waitUntil(5000){imeVisible()}
            compose.runOnIdle{assertTrue(view.terminal.isFocused)}
            toggleFromMenu()
            compose.waitUntil(5000){!imeVisible()}
            compose.runOnIdle {
                view.toggleKeyboard()
                val parent=view.parent as ViewGroup
                val params=view.layoutParams
                parent.removeView(view)
                view.keyboardState.hide()
                parent.addView(view,0,params)
            }
            assertImeRemains(false)
            toggleFromMenu()
            compose.waitUntil(5000){imeVisible()}
            compose.runOnIdle{assertNull(view.terminal.mTermSession)}
        } finally {
            compose.runOnIdle{(view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(view.windowToken,0)}
        }
    }

    @Test fun keyboardButtonShowsHidesAndShowsAgainAfterFocusMoves() {
        mount()
        requireSoftwareImeAndHide()
        try {
            compose.onNodeWithContentDescription("键盘").performClick()
            compose.waitUntil(5000){imeVisible()}
            compose.runOnIdle {
                assertTrue(view.terminal.isFocused)
                assertNull(view.terminal.mTermSession)
            }
            compose.onNodeWithContentDescription("键盘").performClick()
            compose.waitUntil(5000){!imeVisible()}
            compose.runOnIdle {
                assertTrue(otherInput.requestFocus())
                (view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .hideSoftInputFromWindow(view.windowToken,0)
            }
            compose.waitUntil(5000){!imeVisible()}
            compose.onNodeWithContentDescription("键盘").performClick()
            compose.waitUntil(5000){imeVisible()}
            compose.runOnIdle{assertTrue(view.terminal.isFocused)}
        } finally {
            compose.runOnIdle {
                (view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .hideSoftInputFromWindow(view.windowToken,0)
            }
        }
    }

    @Test fun interactionGatePreservesIntentAndRestoresAWorkingInputConnection() {
        mount()
        requireSoftwareImeAndHide()
        try {
            compose.onNodeWithContentDescription("键盘").performClick()
            compose.waitUntil(5000){imeVisible()}
            compose.runOnIdle {
                view.setInteractionAllowed(false)
                assertTrue(view.keyboardState.shown)
                assertNull(view.terminal.onCreateInputConnection(EditorInfo()))
            }
            compose.waitUntil(5000){!imeVisible()}
            compose.runOnIdle {
                view.setInteractionAllowed(true)
                assertTrue(view.keyboardState.shown)
                assertNotNull(view.terminal.onCreateInputConnection(EditorInfo()))
            }
            compose.waitUntil(5000){imeVisible()}
            compose.onNodeWithContentDescription("键盘").performClick()
            compose.waitUntil(5000){!imeVisible()}
            compose.runOnIdle {assertFalse(view.keyboardState.shown)}
        } finally {compose.runOnIdle {view.keyboardState.hide()}}
    }

    @Test fun hideBeforeQueuedShowPreventsTheOldRequestFromReopeningIme() {
        mount()
        requireSoftwareImeAndHide()
        compose.runOnIdle {
            view.toggleKeyboard()
            assertTrue(view.keyboardState.shown)
            view.keyboardState.request(false)
            assertNull(view.terminal.onCreateInputConnection(EditorInfo()))
        }
        assertImeRemains(false)
        compose.runOnIdle {assertFalse(view.keyboardState.shown)}
    }

    @Test fun shortcutAndMenuCanAlternateWithoutSharingAStaleToggle() {
        mount()
        requireSoftwareImeAndHide()
        fun menuToggle() {
            compose.onNodeWithContentDescription("更多操作").performClick()
            compose.onNodeWithText("切换键盘").performClick()
        }
        try {
            repeat(3) {
                compose.onNodeWithContentDescription("键盘").performClick()
                compose.waitUntil(5000){imeVisible()}
                menuToggle()
                compose.waitUntil(5000){!imeVisible()}
                compose.runOnIdle {assertFalse(view.keyboardState.shown)}
                menuToggle()
                compose.waitUntil(5000){imeVisible()}
                compose.onNodeWithContentDescription("键盘").performClick()
                compose.waitUntil(5000){!imeVisible()}
                compose.runOnIdle {assertFalse(view.keyboardState.shown)}
            }
        } finally {compose.runOnIdle {view.keyboardState.hide()}}
    }

    @Test fun unreadyWorkspaceCannotEnableAnImeConnection() {
        mount(workspaceReady={false})
        compose.runOnIdle {
            view.toggleKeyboard()
            assertFalse(view.keyboardState.shown)
            view.keyboardState.request(true)
            assertFalse(view.terminal.onCheckIsTextEditor())
            assertNull(view.terminal.onCreateInputConnection(EditorInfo()))
            view.keyboardState.hide()
        }
    }
}

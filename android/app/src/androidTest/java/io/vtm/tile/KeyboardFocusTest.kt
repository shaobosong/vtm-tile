package io.vtm.tile

import android.content.Context
import android.content.res.Configuration
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Real window and IME interaction only: no session, network, or workspace process. */
class KeyboardFocusTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
    private lateinit var view:TerminalView
    private lateinit var otherInput:EditText
    private val keyboardState=WorkspaceKeyboardState()
    private val menu=WorkspaceMenuState()
    private val workspaceActive=mutableStateOf(true)
    private val dialog=mutableStateOf("")
    private val modifiers=Modifiers()

    private fun mount(includeKeyboardShortcut:Boolean=true,workspaceReady:()->Boolean={true}) {
        compose.setContent {MaterialTheme {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val available=(maxHeight-48.dp-81.dp).coerceAtLeast(0.dp)
                val dismiss:(()->Unit)?=if(menu.expanded)menu::dismiss else null
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                        WorkspaceActionsMenu(onToggleKeyboard={view.toggleKeyboard()},onPaste={},
                            onSettings={dialog.value="settings"},onDetails={dialog.value="details"},onDisconnect={dialog.value="disconnect"},state=menu)
                    }
                    if(workspaceActive.value)AndroidView(factory={context->LinearLayout(context).apply {
                        orientation=LinearLayout.VERTICAL
                        view=TerminalView(context,keyboardState,workspaceReady).also{it.modifierState=modifiers}
                        otherInput=EditText(context)
                        addView(view,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f))
                        addView(otherInput,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT))
                    }},update={view.setInteractionAllowed(dialog.value.isEmpty());view.setMenuDismissHandler(dismiss)},
                        modifier=Modifier.weight(1f).fillMaxWidth())
                    val layout=KeyLayout().let{if(includeKeyboardShortcut)it else it.copy(rows=it.rows.map{row->row.filter{key->key!="keyboard"}})}
                    ShortcutBar(layout,modifiers,{if(it.id=="keyboard")view.toggleKeyboard()},
                        Modifier.testTag("custom-bar"),keyboardMode=keyboardState.mode)
                    WorkspaceInputDock(keyboardState,available,workspaceActive.value,dialog.value.isEmpty(),modifiers,10,
                        {if(it.id=="keyboard")view.toggleKeyboard()},dismissMenu=dismiss)
                }
                WorkspaceMenuShield(menu,Modifier.matchParentSize())
            }
            when(dialog.value){
                "details"->AlertDialog(onDismissRequest={dialog.value=""},title={Text("连接详情")},
                    text={Text("test@example.test")},confirmButton={TextButton(onClick={dialog.value=""}){Text("完成")}})
                "settings"->WorkspaceSettings(WorkspaceSettingsValue(),{},onDismiss={dialog.value=""})
                "disconnect"->DisconnectConfirmationDialog(onDismiss={dialog.value=""},onConfirm={fail("Cancel must not disconnect")})
            }
        }}
        compose.waitUntil(5000){compose.runOnIdle{view.isAttachedToWindow && view.hasWindowFocus()}}
    }
    private fun shortcut()=compose.onNode(hasContentDescription("键盘") and hasAnyAncestor(hasTestTag("custom-bar")))
    private fun imeVisible()=compose.runOnIdle{ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime())==true}
    private fun waitIme(shown:Boolean){compose.waitUntil(5000){imeVisible()==shown}}
    private fun requireIme(){
        compose.runOnIdle {
            val imm=view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            assumeTrue("Requires a software IME",imm.enabledInputMethodList.isNotEmpty())
            assumeTrue("Hardware keyboards can suppress the IME",view.resources.configuration.keyboard==Configuration.KEYBOARD_NOKEYS)
            keyboardState.hide()
        }
        waitIme(false)
    }
    private fun chooseKeyboard(){
        compose.onNodeWithContentDescription("更多操作").performClick()
        compose.onNodeWithText("切换键盘").performClick()
    }
    private fun back(){InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);compose.waitForIdle()}

    @Test fun clicksAndMenuCycleImeAndPanelUntilSystemBackClosesInput(){
        mount();requireIme()
        try {
            repeat(3){
                shortcut().performClick();waitIme(true)
                shortcut().performClick();waitIme(false)
                compose.onNodeWithTag("vtm-key-panel").assertIsDisplayed()
                compose.runOnIdle{assertEquals(WorkspaceInputMode.VTM,keyboardState.mode);assertNull(view.terminal.onCreateInputConnection(EditorInfo()))}
                chooseKeyboard();waitIme(true)
                compose.onNodeWithTag("vtm-key-panel").assertDoesNotExist()
                back();waitIme(false)
                compose.runOnIdle{assertEquals(WorkspaceInputMode.HIDDEN,keyboardState.mode)}
            }
        } finally {compose.runOnIdle{keyboardState.hide()}}
    }
    @Test fun menuOutsideDismissAndBackPreserveInsetsAndFocusOnEveryFrame(){
        mount();requireIme()
        try {
            for(mode in WorkspaceInputMode.entries){
                compose.runOnIdle{keyboardState.hide()};waitIme(false)
                if(mode!=WorkspaceInputMode.HIDDEN){shortcut().performClick();waitIme(true)}
                if(mode==WorkspaceInputMode.VTM){shortcut().performClick();waitIme(false)}
                for(outside in listOf(true,false)){
                    val samples=mutableListOf<Pair<Boolean,Boolean>>()
                    val listener=android.view.ViewTreeObserver.OnPreDrawListener{
                        samples.add((ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime())==true) to view.hasWindowFocus());true
                    }
                    compose.runOnIdle{view.viewTreeObserver.addOnPreDrawListener(listener)}
                    try {
                        compose.onNodeWithContentDescription("更多操作").performClick()
                        compose.onNodeWithText("切换键盘").assertIsDisplayed()
                        if(outside)compose.onNodeWithTag("workspace-menu-shield").performTouchInput{click(androidx.compose.ui.geometry.Offset(8f,height/2f))}
                        else back()
                        compose.onNodeWithText("切换键盘").assertDoesNotExist()
                        compose.runOnIdle{
                            assertEquals(mode,keyboardState.mode)
                            assertTrue(samples.isNotEmpty())
                            assertTrue("Menu moved focus or changed IME visibility: $samples",samples.all{it.first==(mode==WorkspaceInputMode.IME) && it.second})
                        }
                    } finally {compose.runOnIdle{view.viewTreeObserver.removeOnPreDrawListener(listener)}}
                }
            }
        } finally {compose.runOnIdle{menu.dismiss();keyboardState.hide()}}
    }
    @Test fun fixedMenuAndPanelKeyWorkWithoutACustomKeyboardShortcut(){
        mount(includeKeyboardShortcut=false);requireIme()
        try {
            repeat(2){
                chooseKeyboard();waitIme(true)
                chooseKeyboard();waitIme(false)
                compose.onNodeWithTag("vtm-key-grid").performScrollToNode(hasContentDescription("键盘"))
                compose.onNodeWithContentDescription("键盘").performClick();waitIme(true)
                back();waitIme(false)
            }
        } finally {compose.runOnIdle{keyboardState.hide()}}
    }
    @Test fun keyboardLongPressRunsExactlyOneSwitch(){
        mount();requireIme()
        try {
            shortcut().performTouchInput{longClick(durationMillis=1200)};waitIme(true)
            shortcut().performTouchInput{longClick(durationMillis=1200)};waitIme(false)
            compose.runOnIdle{assertEquals(WorkspaceInputMode.VTM,keyboardState.mode)}
            shortcut().performClick();waitIme(true)
        } finally {compose.runOnIdle{keyboardState.hide()}}
    }
    @Test fun externalDismissalUpdatesStateAndNextClickOpensIme(){
        mount();requireIme()
        try {
            shortcut().performClick();waitIme(true)
            compose.runOnIdle{(view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(view.windowToken,0)}
            compose.waitUntil(5000){compose.runOnIdle{keyboardState.mode==WorkspaceInputMode.HIDDEN}}
            waitIme(false);shortcut().performClick();waitIme(true)
        } finally {compose.runOnIdle{keyboardState.hide()}}
    }
    @Test fun dialogsPreserveIntentAndRestoreInput(){
        mount();requireIme()
        try {
            for(shown in listOf(false,true)){
                if(shown){shortcut().performClick();waitIme(true)}
                for(action in listOf("连接详情","设置","断开连接")){
                    compose.onNodeWithContentDescription("更多操作").performClick()
                    compose.onNodeWithText(action).performClick()
                    compose.onNodeWithText(if(action=="连接详情")"完成" else "取消").performClick()
                    waitIme(shown)
                    compose.runOnIdle{assertEquals(shown,keyboardState.shown)}
                }
            }
        } finally {compose.runOnIdle{keyboardState.hide()}}
    }
    @Test fun focusRecoveryPolicyAndInputConnectionRemainSessionOwned(){
        val previous=compose.activity.window.attributes.softInputMode
        mount()
        compose.runOnIdle{
            assertTrue(otherInput.requestFocusFromTouch());assertTrue(view.terminal.requestFocus())
            assertNull(view.terminal.mTermSession);assertNull(view.terminal.onCreateInputConnection(EditorInfo()))
            view.toggleKeyboard();assertNotNull(view.terminal.onCreateInputConnection(EditorInfo()))
            view.setInteractionAllowed(false);assertTrue(keyboardState.shown)
            assertNull(view.terminal.onCreateInputConnection(EditorInfo()))
            view.setInteractionAllowed(true);assertNotNull(view.terminal.onCreateInputConnection(EditorInfo()))
            keyboardState.hide();view.onWindowFocusChanged(false);view.onWindowFocusChanged(true)
            assertFalse(keyboardState.shown)
            assertEquals(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN,
                compose.activity.window.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE)
            workspaceActive.value=false
        }
        compose.runOnIdle{assertEquals(previous,compose.activity.window.attributes.softInputMode)}
    }
    @Test fun queuedShowCannotReopenAfterHideAndHostDetach(){
        mount();requireIme()
        compose.runOnIdle{
            view.toggleKeyboard();keyboardState.hide()
            assertNull(view.terminal.onCreateInputConnection(EditorInfo()))
            val parent=view.parent as ViewGroup
            val params=view.layoutParams
            parent.removeView(view);parent.addView(view,0,params)
        }
        waitIme(false)
        compose.runOnIdle{assertEquals(WorkspaceInputMode.HIDDEN,keyboardState.mode)}
    }
    @Test fun unreadyWorkspaceCannotEnableAnImeConnection(){
        mount(workspaceReady={false})
        compose.runOnIdle{
            view.toggleKeyboard();assertFalse(keyboardState.shown)
            keyboardState.request(true);assertNull(view.terminal.onCreateInputConnection(EditorInfo()))
            keyboardState.hide()
        }
    }
}

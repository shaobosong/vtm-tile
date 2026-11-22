package io.vtm.tile

import android.content.Context
import android.view.KeyEvent
import android.widget.FrameLayout
import android.widget.ImageView
import kotlinx.coroutines.*
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView as TermuxView

/** Shared by shortcut dispatch and its process-free mapping tests. */
internal fun shortcutAndroidKeyCode(vk:Int):Int?=when(vk) {
    8->KeyEvent.KEYCODE_DEL;9->KeyEvent.KEYCODE_TAB;13->KeyEvent.KEYCODE_ENTER;27->KeyEvent.KEYCODE_ESCAPE
    33->KeyEvent.KEYCODE_PAGE_UP;34->KeyEvent.KEYCODE_PAGE_DOWN;35->KeyEvent.KEYCODE_MOVE_END;36->KeyEvent.KEYCODE_MOVE_HOME
    37->KeyEvent.KEYCODE_DPAD_LEFT;38->KeyEvent.KEYCODE_DPAD_UP;39->KeyEvent.KEYCODE_DPAD_RIGHT;40->KeyEvent.KEYCODE_DPAD_DOWN
    32->KeyEvent.KEYCODE_SPACE;45->KeyEvent.KEYCODE_INSERT;46->KeyEvent.KEYCODE_FORWARD_DEL
    in 112..123->KeyEvent.KEYCODE_F1+vk-112
    else->null
}

/** Adapts Termux input and painting to authentication and DirectVT workspace screens. */
class TerminalView internal constructor(context:Context,val keyboardState:WorkspaceKeyboardState,
    private val workspaceReady:()->Boolean):FrameLayout(context) {
    constructor(context:Context,keyboardState:WorkspaceKeyboardState=WorkspaceKeyboardState()):this(context,keyboardState,
        {Workspace.direct?.screen!=null && Workspace.attempt.phase==ConnectionPhase.RUNNING})
    val terminal=TermuxView(context,null)
    private val backdrop=ImageView(context).apply{scaleType=ImageView.ScaleType.CENTER_CROP;setBackgroundColor(android.graphics.Color.BLACK);visibility=GONE}
    private val imageShade=android.view.View(context).apply{setBackgroundColor(android.graphics.Color.BLACK);visibility=GONE;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO}
    private var appliedBackground:WorkspaceBackground?=null
    private var backgroundJob:Job?=null
    private val backgroundScope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    var modifierState:Modifiers?=null
    private val settingsStore=WorkspaceSettingsStore(context)
    private var font=settingsStore.load().font
    private val fonts=WorkspaceFonts(context)
    private var appliedFamily:List<String>?=null
    private val pinchFontScale=PinchFontScale()
    private var appliedInputMode=TerminalInputMode.DIRECT
    private var appliedFit=false
    private val keyboard=WorkspaceKeyboardController(terminal,keyboardState,readAllowed={inputEnabled},cancelGesture={terminal.cancelAnchoredDrag()})
    private val trackpad:TrackpadController=TrackpadController(terminal,{trackpadOverlay.invalidate()},::scaleFont,::beginFontScale,pinchFontScale::end)
    private val trackpadOverlay:android.view.View=object:android.view.View(context) {
        init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(canvas:android.graphics.Canvas) { if(interactionAllowed)trackpad.draw(canvas) }
    }
    private val fontSizeOverlay=FontSizeOverlay(context)
    internal fun setFontSizeOverlayColors(colors:androidx.compose.material3.ColorScheme) { fontSizeOverlay.setColors(colors) }
    fun setInputMode(mode:TerminalInputMode,fit:Boolean,settings:TrackpadSettings=TrackpadSettings()) {
        if(mode!=appliedInputMode || fit!=appliedFit)pinchFontScale.end()
        appliedInputMode=mode;appliedFit=fit
        trackpad.configure(mode,fit,settings)
    }
    init {
        isFocusable=false
        isFocusableInTouchMode=false
        // Termux normally supplies this through its XML layout. Our View is created in code.
        terminal.isFocusable=true
        terminal.isFocusableInTouchMode=true
        addView(backdrop,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        addView(imageShade,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        addView(terminal,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        addView(trackpadOverlay,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        addView(fontSizeOverlay,LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT,android.view.Gravity.CENTER))
        terminal.setTerminalViewClient(object:TermuxCallbacks() {
            override fun onKeyDown(code:Int,e:KeyEvent,session:TerminalSession?)=!inputEnabled || directPhysical(code,e,true)
            override fun isSoftKeyboardEnabled()=keyboard.enabled && inputEnabled
            override fun onBackBeforeIme(event:KeyEvent)=keyboard.backBeforeIme(event)
            override fun onScaleBegin() = beginFontScale()
            override fun onScaleEnd() = pinchFontScale.end()
            override fun onScale(scale:Float):Float {
                scaleFont(scale)
                return 1f
            }
            override fun readControlKey()=modifierState?.ctrl!=0 && modifierState!=null
            override fun readAltKey()=modifierState?.alt!=0 && modifierState!=null
            override fun readShiftKey()=modifierState?.shift!=0 && modifierState!=null
            override fun onKeyUp(code:Int,e:KeyEvent):Boolean {if(!inputEnabled)return true;val sent=directPhysical(code,e,false);modifierState?.consume();return !inputEnabled || sent}
            override fun onCodePoint(code:Int,ctrl:Boolean,session:TerminalSession?):Boolean {
                // Termux has already sampled the modifier state for this code point.
                modifierState?.consume();return !inputEnabled
            }
        })
        // setTextSize creates Termux's renderer with the default monospace face.
        // setTypeface requires an existing renderer and cannot be called first.
        setFontSize(font,false)
        setFontFamily(settingsStore.load().fontIds)
    }
    private var directEmulator:com.termux.terminal.TerminalEmulator?=null
    private var directSize=0L
    private var directAccent=0
    private val directPressedText=mutableMapOf<Int,String>()
    private fun vk(code:Int)=when(code){
        in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z->65+code-KeyEvent.KEYCODE_A
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9->48+code-KeyEvent.KEYCODE_0
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9->96+code-KeyEvent.KEYCODE_NUMPAD_0
        KeyEvent.KEYCODE_SEMICOLON->186;KeyEvent.KEYCODE_EQUALS->187;KeyEvent.KEYCODE_COMMA->188
        KeyEvent.KEYCODE_MINUS->189;KeyEvent.KEYCODE_PERIOD->190;KeyEvent.KEYCODE_SLASH->191
        KeyEvent.KEYCODE_GRAVE->192;KeyEvent.KEYCODE_LEFT_BRACKET->219;KeyEvent.KEYCODE_BACKSLASH->220
        KeyEvent.KEYCODE_RIGHT_BRACKET->221;KeyEvent.KEYCODE_APOSTROPHE->222
        KeyEvent.KEYCODE_NUMPAD_MULTIPLY->106;KeyEvent.KEYCODE_NUMPAD_ADD->107
        KeyEvent.KEYCODE_NUMPAD_SUBTRACT->109;KeyEvent.KEYCODE_NUMPAD_DOT->110;KeyEvent.KEYCODE_NUMPAD_DIVIDE->111
        KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER->13
        KeyEvent.KEYCODE_TAB->9;KeyEvent.KEYCODE_ESCAPE->27;KeyEvent.KEYCODE_DEL->8
        KeyEvent.KEYCODE_INSERT->45;KeyEvent.KEYCODE_FORWARD_DEL->46;KeyEvent.KEYCODE_SPACE->32
        KeyEvent.KEYCODE_DPAD_LEFT->37;KeyEvent.KEYCODE_DPAD_UP->38;KeyEvent.KEYCODE_DPAD_RIGHT->39;KeyEvent.KEYCODE_DPAD_DOWN->40
        KeyEvent.KEYCODE_MOVE_HOME->36;KeyEvent.KEYCODE_MOVE_END->35;KeyEvent.KEYCODE_PAGE_UP->33;KeyEvent.KEYCODE_PAGE_DOWN->34
        in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12->112+code-KeyEvent.KEYCODE_F1
        KeyEvent.KEYCODE_CTRL_LEFT,KeyEvent.KEYCODE_CTRL_RIGHT->17
        KeyEvent.KEYCODE_ALT_LEFT,KeyEvent.KEYCODE_ALT_RIGHT->18
        KeyEvent.KEYCODE_SHIFT_LEFT,KeyEvent.KEYCODE_SHIFT_RIGHT->16
        else->0
    }
    private fun directPhysical(code:Int,e:KeyEvent,down:Boolean):Boolean {
        val connection=Workspace.direct?.takeIf{it.screen!=null}?:return false
        if(code==KeyEvent.KEYCODE_BACK || e.isSystem)return false
        if(e.action==KeyEvent.ACTION_MULTIPLE && e.characters!=null){connection.text(e.characters,modifierState?.mask?:0);modifierState?.consume();return true}
        var physicalMods=0
        val rightAlt=e.metaState and KeyEvent.META_ALT_RIGHT_ON!=0
        if(!rightAlt && e.isCtrlPressed)physicalMods=physicalMods or 1;if(!rightAlt && e.isAltPressed)physicalMods=physicalMods or 4;if(e.isShiftPressed)physicalMods=physicalMods or 16
        if(!down){if(vk(code)==17)physicalMods=physicalMods and 1.inv();if(vk(code)==18)physicalMods=physicalMods and 4.inv();if(vk(code)==16)physicalMods=physicalMods and 16.inv()}
        val mods=physicalMods or (modifierState?.mask?:0)
        var unicode=e.getUnicodeChar(e.metaState and KeyEvent.META_CTRL_MASK.inv() and (KeyEvent.META_ALT_LEFT_ON or KeyEvent.META_ALT_ON).inv())
        if(unicode and android.view.KeyCharacterMap.COMBINING_ACCENT!=0){
            if(down){if(directAccent!=0)connection.text(String(Character.toChars(directAccent)),mods);directAccent=unicode and android.view.KeyCharacterMap.COMBINING_ACCENT_MASK}
            return true
        }
        if(down && directAccent!=0 && unicode>0){
            val composed=android.view.KeyCharacterMap.getDeadChar(directAccent,unicode)
            if(composed!=0)unicode=composed else connection.text(String(Character.toChars(directAccent)),mods)
            directAccent=0
        }
        var value=if(unicode in 1..0x10ffff)String(Character.toChars(unicode)) else ""
        if(mods and 1!=0 && vk(code) in 65..90)value=(vk(code)-64).toChar().toString()
        if(!rightAlt && unicode>0)value=DirectKeys.control(unicode,mods)
        if(vk(code) in listOf(8,9,13,27))value=DirectKeys.namedText(vk(code),mods)
        if(down)directPressedText[code]=value else value=directPressedText.remove(code)?:value
        connection.key(if(rightAlt)0 else vk(code).takeIf{it!=0}?:DirectKeys.virtual(unicode),value,mods,if(down)if(e.repeatCount>0)2 else 1 else 0)
        if(!down){modifierState?.consume();connection.key(0,"",physicalMods or (modifierState?.mask?:0),0)}
        return true
    }
    private fun showDirect(screen:DirectVtScreen) {
        val output=object:com.termux.terminal.TerminalOutput(){
            override fun write(data:ByteArray,offset:Int,count:Int){}
            override fun titleChanged(old:String?,new:String?){}
            override fun onCopyTextToClipboard(text:String){}
            override fun onPasteTextFromClipboard(){}
            override fun onBell(){}
            override fun onColorsChanged(){}
        }
        val emulator=directEmulator?:com.termux.terminal.TerminalEmulator(output,screen.columns,screen.rows,8,16,screen.rows,TermuxCallbacks()).also{directEmulator=it}
        emulator.setDirectScreen(screen)
        terminal.directInput=object:TermuxView.DirectInput {
            override fun text(codePoint:Int,ctrl:Boolean,alt:Boolean,shift:Boolean){if(!inputEnabled)return;Workspace.direct?.text(String(Character.toChars(codePoint)),(if(ctrl)1 else 0) or (if(alt)4 else 0) or (if(shift)16 else 0))}
            override fun key(keyCode:Int,modifiers:Int){
                if(!inputEnabled)return
                val mods=(if(modifiers and com.termux.terminal.KeyHandler.KEYMOD_CTRL!=0)1 else 0) or (if(modifiers and com.termux.terminal.KeyHandler.KEYMOD_ALT!=0)4 else 0) or (if(modifiers and com.termux.terminal.KeyHandler.KEYMOD_SHIFT!=0)16 else 0)
                val value=DirectKeys.namedText(vk(keyCode),mods)
                Workspace.direct?.key(vk(keyCode),value,mods);Workspace.direct?.key(vk(keyCode),value,mods,0);Workspace.direct?.key(0,"",modifierState?.mask?:0,0)
            }
            override fun mouse(button: Int, x: Int, y: Int, pressed: Boolean) {
                if(!inputEnabled)return
                Workspace.direct?.mouse(
                    button, x.coerceIn(0, screen.columns - 1), y.coerceIn(0, screen.rows - 1),
                    pressed, modifierState?.mask ?: 0
                )
            }
            override fun cancelMouse() {
                Workspace.direct?.cancelMouse(modifierState?.mask ?: 0)
            }
            override fun paste(text:String){if(!inputEnabled)return;Workspace.direct?.paste(text)}
            override fun resize(columns:Int,rows:Int){if(!inputEnabled)return;val value=(columns.toLong() shl 32) or rows.toLong();if(value!=directSize){directSize=value;Workspace.direct?.resize(columns,rows)}}
        }
        terminal.attachDirectScreen(emulator, terminal.directInput)
        trackpad.updateGeometry()
    }
    fun bind() {
        if(!interactionAllowed)return
        val screen = Workspace.direct?.screen
        if (screen != null) {
            showDirect(screen)
            terminal.onScreenUpdated()
        } else {
            pinchFontScale.end()
            fontSizeOverlay.clear()
            trackpad.cancel()
            terminal.cancelGestureDrag()
            terminal.stopTextSelectionMode(true)
            terminal.directInput = null
            terminal.mEmulator = null
            trackpadOverlay.invalidate()
            directEmulator = null
            directSize = 0
            directAccent = 0
            directPressedText.clear()
        }
    }
    private fun beginFontScale() {
        if(inputEnabled)pinchFontScale.begin(font) else pinchFontScale.end()
    }
    private fun scaleFont(factor:Float) {
        if(!inputEnabled){pinchFontScale.end();return}
        val next=pinchFontScale.scale(factor)?:return
        applyFontSize(next.toFloat(),true)
        fontSizeOverlay.showSize(font)
    }
    fun setFontSize(size:Float,persist:Boolean=true) {
        val next=normalizedFontSize(size)
        if(next==font && terminal.mRenderer!=null)return
        pinchFontScale.end()
        applyFontSize(next,persist)
    }
    private fun applyFontSize(next:Float,persist:Boolean) {
        if(next==font && terminal.mRenderer!=null)return
        font=next
        terminal.setTextSize((font*resources.displayMetrics.density).toInt().coerceAtLeast(1))
        trackpad.updateGeometry()
        if(persist)settingsStore.save(settingsStore.load().copy(font=font))
    }
    fun setFontFamily(ids:List<String>) {
        if(appliedFamily==ids)return
        val styles=fonts.styles(ids)
        terminal.setFontStyles(styles.faces,styles.bold,styles.italic)
        appliedFamily=ids.toList()
    }
    fun setFontFile(id:String?) = setFontFamily(listOfNotNull(id))
    fun setWorkspaceBackground(value:WorkspaceBackground) {
        val next=value.normalized()
        imageShade.alpha=next.dim
        if(appliedBackground?.copy(dim=next.dim)==next){appliedBackground=next;return}
        appliedBackground=next
        backgroundJob?.cancel()
        imageShade.visibility=GONE
        backdrop.setImageDrawable(null)
        backdrop.visibility=if(next.mode=="color")VISIBLE else GONE
        backdrop.setBackgroundColor(if(next.mode=="color")next.color else android.graphics.Color.BLACK)
        terminal.customBackground=next.mode=="color"
        terminal.invalidate()
        if(next.mode=="image")backgroundJob=backgroundScope.launch {
            val bitmap=withContext(Dispatchers.IO){WorkspaceBackgroundImages(context).load(next.image)}
            if(appliedBackground?.copy(dim=next.dim)==next) {
                imageShade.visibility=if(bitmap!=null)VISIBLE else GONE
                backdrop.setImageBitmap(bitmap)
                backdrop.visibility=if(bitmap!=null)VISIBLE else GONE
                terminal.customBackground=bitmap!=null
                terminal.invalidate()
            }
        }
    }
    private var interactionAllowed=true
    fun setInteractionAllowed(allowed:Boolean) {
        if(interactionAllowed==allowed){keyboard.interactionChanged();return}
        interactionAllowed=allowed
        trackpadOverlay.invalidate()
        if(!allowed){
            pinchFontScale.end()
            fontSizeOverlay.clear()
            trackpad.cancel()
            terminal.cancelGestureDrag()
            terminal.stopTextSelectionMode(true)
            directAccent=0;directPressedText.clear();modifierState?.clear()
        }
        keyboard.interactionChanged()
    }
    override fun dispatchTouchEvent(event:android.view.MotionEvent):Boolean {
        if(!interactionAllowed)return true
        if(event.actionMasked==android.view.MotionEvent.ACTION_CANCEL){pinchFontScale.end();fontSizeOverlay.clear()}
        if(inputEnabled && trackpad.touch(event))return true
        return super.dispatchTouchEvent(event)
    }
    override fun dispatchGenericMotionEvent(event:android.view.MotionEvent):Boolean {
        if(!interactionAllowed)return true
        if(event.isFromSource(android.view.InputDevice.SOURCE_MOUSE))trackpad.physicalMouse()
        return super.dispatchGenericMotionEvent(event)
    }
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        super.onSizeChanged(w,h,oldw,oldh)
        pinchFontScale.end()
        trackpad.cancel()
    }
    override fun onLayout(changed:Boolean,left:Int,top:Int,right:Int,bottom:Int) {
        super.onLayout(changed,left,top,right,bottom)
        trackpad.updateGeometry()
    }
    override fun onWindowVisibilityChanged(visibility:Int) {
        super.onWindowVisibilityChanged(visibility)
        if(visibility!=VISIBLE){pinchFontScale.end();fontSizeOverlay.clear();trackpad.cancel()}
    }
    override fun dispatchKeyEvent(event:KeyEvent):Boolean = if(!interactionAllowed)true else super.dispatchKeyEvent(event)
    private val inputEnabled get() = interactionAllowed && workspaceReady()
    fun paste(text: String) { if (inputEnabled) Workspace.direct?.paste(text) }
    fun text(s:String) { if(!inputEnabled)return;val value=if(modifierState?.shift in 1..2)shiftedAscii(s) else s;value.codePoints().forEach {terminal.inputCodePoint(it,false,false)};modifierState?.consume() }
    fun special(vk:Int,id:Int,s:String="") {
        if(!inputEnabled)return
        val code=shortcutAndroidKeyCode(vk)?:run{text(s);return}
        terminal.onKeyDown(code,KeyEvent(KeyEvent.ACTION_DOWN,code))
        terminal.onKeyUp(code,KeyEvent(KeyEvent.ACTION_UP,code));modifierState?.consume()
    }
    fun toggleKeyboard(){if(inputEnabled)keyboard.toggle()}
    internal fun setMenuDismissHandler(handler:(()->Unit)?)=keyboard.setMenuDismissHandler(handler)
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        trackpad.attach()
        setWorkspaceBackground(settingsStore.load().background)
        keyboard.attach()
    }
    override fun onWindowFocusChanged(hasWindowFocus:Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        keyboard.focusChanged(hasWindowFocus)
        if(inputEnabled)Workspace.direct?.focus(hasWindowFocus)
        if(!hasWindowFocus){pinchFontScale.end();fontSizeOverlay.clear();trackpad.cancel();directAccent=0;directPressedText.clear()}
    }
    override fun onDetachedFromWindow() {
        pinchFontScale.end()
        fontSizeOverlay.clear()
        trackpad.dispose()
        backgroundJob?.cancel()
        imageShade.visibility=GONE
        appliedBackground=null
        backdrop.setImageDrawable(null)
        keyboard.detach()
        super.onDetachedFromWindow()
    }
}

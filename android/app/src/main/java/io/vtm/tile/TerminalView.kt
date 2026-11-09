package io.vtm.tile

import android.content.Context
import android.view.KeyEvent
import android.widget.FrameLayout
import android.widget.ImageView
import kotlinx.coroutines.*
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView as TermuxView

/** Layout/input adapter only. All terminal parsing and painting belongs to Termux. */
class TerminalView(context:Context,val keyboardState:WorkspaceKeyboardState=WorkspaceKeyboardState()):FrameLayout(context) {
    val terminal=TermuxView(context,null)
    private val backdrop=ImageView(context).apply{scaleType=ImageView.ScaleType.CENTER_CROP;setBackgroundColor(android.graphics.Color.BLACK);visibility=GONE}
    private val imageShade=android.view.View(context).apply{setBackgroundColor(android.graphics.Color.BLACK);visibility=GONE;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO}
    private var appliedBackground:WorkspaceBackground?=null
    private var backgroundJob:Job?=null
    private val backgroundScope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    var modifierState:Modifiers?=null
    var beforeKeyboardBack:(()->Boolean)?=null
    private val settingsStore=WorkspaceSettingsStore(context)
    private var font=settingsStore.load().font
    private val fonts=WorkspaceFonts(context)
    private var appliedFont:String?=null
    private val keyboard=WorkspaceKeyboardController(terminal,keyboardState){beforeKeyboardBack?.invoke()==true}
    init {
        isFocusable=false
        isFocusableInTouchMode=false
        // Termux normally supplies this through its XML layout. Our View is created in code.
        terminal.isFocusable=true
        terminal.isFocusableInTouchMode=true
        addView(backdrop,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        addView(imageShade,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        addView(terminal,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        terminal.setTerminalViewClient(object:TermuxCallbacks() {
            override fun onKeyDown(code:Int,e:KeyEvent,session:TerminalSession)=!inputEnabled
            override fun isSoftKeyboardEnabled()=keyboard.enabled && inputEnabled
            override fun onBackBeforeIme(event:KeyEvent)=keyboard.backBeforeIme(event)
            override fun onScale(scale:Float):Float {
                if(scale<.9f || scale>1.1f) { setFontSize(font*scale);return 1f };return scale
            }
            override fun readControlKey()=modifierState?.ctrl!=0 && modifierState!=null
            override fun readAltKey()=modifierState?.alt!=0 && modifierState!=null
            override fun readShiftKey()=modifierState?.shift!=0 && modifierState!=null
            override fun onKeyUp(code:Int,e:KeyEvent):Boolean {modifierState?.consume();return !inputEnabled}
            override fun onCodePoint(code:Int,ctrl:Boolean,session:TerminalSession):Boolean {
                // Termux has already sampled the modifier state for this code point.
                modifierState?.consume();return !inputEnabled
            }
        })
        // setTextSize creates Termux's renderer with the default monospace face.
        // setTypeface requires an existing renderer and cannot be called first.
        setFontSize(font,false)
        setFontFile(settingsStore.load().fontFile)
    }
    fun bind(session:TerminalSession?) {
        if(session==null){terminal.cancelGestureDrag();terminal.stopTextSelectionMode(true)}
        if(session!=null && terminal.mTermSession!==session) {
            // A session stopped before its first layout must never launch on a later rebind.
            if(Workspace.attempt.phase==ConnectionPhase.FINISHED && session.emulator==null)return
            try {terminal.attachSession(session)} catch(e:RuntimeException) {
                session.requestStop()
                Workspace.owner?.fail("终端启动失败：${e.message}")
                return
            }
        }
        if(session?.emulator!=null)terminal.onScreenUpdated()
    }
    fun setFontSize(size:Float,persist:Boolean=true) {
        val next=size.coerceIn(8f,24f)
        if(next==font && terminal.mRenderer!=null)return
        font=next
        terminal.setTextSize((font*resources.displayMetrics.density).toInt().coerceAtLeast(1))
        if(persist)settingsStore.save(settingsStore.load().copy(font=font))
    }
    fun setFontFile(id:String?) {
        if(appliedFont==id)return
        terminal.setTypeface(fonts.load(id)?:android.graphics.Typeface.MONOSPACE)
        appliedFont=id
    }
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
    private val inputEnabled get()=terminal.mTermSession?.isRunning==true && terminal.mTermSession===Workspace.session && Workspace.attempt.phase==ConnectionPhase.RUNNING
    fun paste(s:String) { if(inputEnabled)terminal.mTermSession?.emulator?.paste(s) }
    fun text(s:String) { if(!inputEnabled)return;val value=if(modifierState?.shift in 1..2)shiftedAscii(s) else s;value.codePoints().forEach {terminal.inputCodePoint(it,false,false)};modifierState?.consume() }
    fun special(vk:Int,id:Int,s:String="") {
        if(!inputEnabled)return
        val code=when(vk) {
            8->KeyEvent.KEYCODE_DEL;9->KeyEvent.KEYCODE_TAB;13->KeyEvent.KEYCODE_ENTER;27->KeyEvent.KEYCODE_ESCAPE
            33->KeyEvent.KEYCODE_PAGE_UP;34->KeyEvent.KEYCODE_PAGE_DOWN;35->KeyEvent.KEYCODE_MOVE_END;36->KeyEvent.KEYCODE_MOVE_HOME
            37->KeyEvent.KEYCODE_DPAD_LEFT;38->KeyEvent.KEYCODE_DPAD_UP;39->KeyEvent.KEYCODE_DPAD_RIGHT;40->KeyEvent.KEYCODE_DPAD_DOWN
            46->KeyEvent.KEYCODE_FORWARD_DEL
            in 112..123->KeyEvent.KEYCODE_F1+vk-112
            else->{text(s);return}
        }
        terminal.onKeyDown(code,KeyEvent(KeyEvent.ACTION_DOWN,code))
        terminal.onKeyUp(code,KeyEvent(KeyEvent.ACTION_UP,code));modifierState?.consume()
    }
    fun toggleKeyboard(){if(inputEnabled)keyboardState.toggle()}
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        setWorkspaceBackground(settingsStore.load().background)
        keyboard.attach()
    }
    override fun onWindowFocusChanged(hasWindowFocus:Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        keyboard.focusChanged(hasWindowFocus)
    }
    override fun onDetachedFromWindow() {
        backgroundJob?.cancel()
        imageShade.visibility=GONE
        appliedBackground=null
        backdrop.setImageDrawable(null)
        keyboard.detach()
        super.onDetachedFromWindow()
    }
}

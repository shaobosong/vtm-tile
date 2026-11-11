package io.vtm.tile

import android.view.KeyEvent
import android.view.MotionEvent
import android.util.Log
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalViewClient

/** Defaults shared by service callbacks and the view adapter. No Activity is held by a session. */
open class TermuxCallbacks : TerminalSessionClient, TerminalViewClient {
    override fun onTextChanged(session:TerminalSession) {}
    override fun onTitleChanged(session:TerminalSession) {}
    override fun onSessionFinished(session:TerminalSession) {}
    override fun onCopyTextToClipboard(session:TerminalSession,text:String) {}
    override fun onPasteTextFromClipboard(session:TerminalSession) {}
    override fun onBell(session:TerminalSession) {}
    override fun onColorsChanged(session:TerminalSession) {}
    override fun onTerminalCursorStateChange(state:Boolean) {}
    override fun getTerminalCursorStyle():Int = 0
    override fun onScale(scale:Float):Float = scale
    override fun onSingleTapUp(e:MotionEvent) {}
    override fun shouldBackButtonBeMappedToEscape() = false
    override fun shouldEnforceCharBasedInput() = false
    override fun shouldUseCtrlSpaceWorkaround() = true
    override fun isTerminalViewSelected() = true
    override fun copyModeChanged(copyMode:Boolean) {}
    override fun onKeyDown(code:Int,e:KeyEvent,session:TerminalSession?) = false
    override fun onKeyUp(code:Int,e:KeyEvent) = false
    override fun onLongPress(e:MotionEvent) = false
    override fun readControlKey() = false
    override fun readAltKey() = false
    override fun readShiftKey() = false
    override fun readFnKey() = false
    override fun onCodePoint(code:Int,ctrl:Boolean,session:TerminalSession?) = false
    override fun onEmulatorSet() {}
    override fun logError(tag:String,message:String) { Log.e(tag,message) }
    override fun logWarn(tag:String,message:String) { Log.w(tag,message) }
    override fun logInfo(tag:String,message:String) { Log.i(tag,message) }
    override fun logDebug(tag:String,message:String) { Log.d(tag,message) }
    override fun logVerbose(tag:String,message:String) { Log.v(tag,message) }
    override fun logStackTraceWithMessage(tag:String,message:String,e:Exception) { Log.e(tag,message,e) }
    override fun logStackTrace(tag:String,e:Exception) { Log.e(tag,"Terminal error",e) }
}
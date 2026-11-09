package io.vtm.tile

import android.app.*
import android.content.*
import androidx.compose.runtime.*
import com.termux.terminal.TerminalSession

data class Profile(val name:String,val host:String,val port:Int,val user:String,val command:String)
object Workspace {
    var local by mutableStateOf(false)
    var pending:((ConnectionService)->Unit)?=null
    var status by mutableStateOf("尚未连接")
    // connected means the interactive terminal is available, not that SSH authenticated.
    var connected by mutableStateOf(false)
    var profile by mutableStateOf<Profile?>(null)
    var busy by mutableStateOf(false)
    var session by mutableStateOf<TerminalSession?>(null)
    var revision by mutableIntStateOf(0)
    internal var hostKeyRequest by mutableStateOf<HostKeyRequest?>(null)
    var keyboardState=WorkspaceKeyboardState()
    internal var attempt by mutableStateOf(ConnectionAttempt())
    internal var owner:ConnectionService?=null
    fun connect(context:Context,profile:LocalProfile) {
        if(busy || owner!=null)return
        attempt=attempt.start(profile)
        busy=true;local=true;connected=false;session=null
        pending={it.connectSsh(profile)}
        try {context.startForegroundService(Intent(context,ConnectionService::class.java))}
        catch(e:Exception){pending=null;busy=false;attempt=attempt.finish(attempt.generation,"启动失败：${e.message}");status=attempt.reason.orEmpty()}
    }
    fun disconnect(context:Context) {
        hostKeyRequest?.answer(false);hostKeyRequest=null
        keyboardState.hide()
        attempt=attempt.cancel()
        pending=null
        session=null;connected=false;profile=null
        if(owner!=null)owner?.disconnect() else busy=false
    }
}
class ConnectionService:Service() {
    private var session:TerminalSession?=null
    private var intentional=false
    private var generation=0L
    private var failureReason:String?=null
    private var destroyed=false
    private var hostKeyBridge:HostKeyBridge?=null
    private fun closeHostKeyBridge(){hostKeyBridge?.close();hostKeyBridge=null;Workspace.hostKeyRequest=null}
    private lateinit var settings:WorkspaceSettingsStore
    private lateinit var keepAlive:ConnectionKeepAlive
    private val settingsListener=SharedPreferences.OnSharedPreferenceChangeListener{_,key->
        if(key=="keepAlive")syncKeepAlive()
    }
    override fun onCreate() {
        super.onCreate()
        Workspace.owner=this
        settings=WorkspaceSettingsStore(this)
        val lock=getSystemService(android.os.PowerManager::class.java)
            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK,"vtm-tile:connection")
        lock.setReferenceCounted(false)
        keepAlive=ConnectionKeepAlive({lock.acquire()},{if(lock.isHeld)lock.release()})
        settings.preferences.registerOnSharedPreferenceChangeListener(settingsListener)
    }
    private fun syncKeepAlive()=keepAlive.update(settings.load().keepAlive,session?.isRunning==true)
    override fun onBind(i:Intent?)=null
    override fun onStartCommand(i:Intent?,flags:Int,id:Int):Int {
        if(i?.action=="disconnect"){Workspace.disconnect(this);return START_NOT_STICKY}
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("connection","工作区",NotificationManager.IMPORTANCE_LOW))
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        val stop=PendingIntent.getService(this,1,Intent(this,ConnectionService::class.java).setAction("disconnect"),PendingIntent.FLAG_IMMUTABLE)
        startForeground(1,Notification.Builder(this,"connection").setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("VTM Tile · SSH 终端").setContentText("认证及远端状态请查看终端").setContentIntent(open).addAction(Notification.Action.Builder(null,"断开",stop).build()).setOngoing(true).build())
        Workspace.pending?.also {Workspace.pending=null;it(this)}
        if(session==null && Workspace.attempt.phase!=ConnectionPhase.FINISHED)stopSelf()
        return START_NOT_STICKY
    }
    fun connectSsh(profile:LocalProfile) {
        if(session!=null)return
        generation=Workspace.attempt.generation
        Workspace.keyboardState=WorkspaceKeyboardState()
        try {
            val bridge=HostKeyBridge(
                publish={Workspace.hostKeyRequest=it},
                failure={reason->fail(reason)}
            )
            hostKeyBridge=bridge
            bridge.start()
            val callbacks=object:TermuxCallbacks() {
                override fun onTextChanged(s:TerminalSession){if(session===s)Workspace.revision++}
                override fun onColorsChanged(s:TerminalSession){onTextChanged(s)}
                override fun onSessionFinished(s:TerminalSession){
                    if(session!==s)return
                    closeHostKeyBridge()
                    complete(failureReason ?: "SSH 终端已退出（${s.exitStatus}）")
                }
                override fun onCopyTextToClipboard(s:TerminalSession,text:String){
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("终端",text))
                }
                override fun onPasteTextFromClipboard(s:TerminalSession){
                    getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(this@ConnectionService)?.let {s.emulator?.paste(it.toString())}
                }
            }
            session=LocalConnection.create(this,profile,callbacks,bridge.environment)
            syncKeepAlive()
            Workspace.session=session
            Workspace.profile=Profile(profile.name,profile.host,profile.port,profile.user,SshLaunch.preview(profile))
            Workspace.status="SSH 终端运行中 · 请在终端完成认证"
            Workspace.connected=true;Workspace.busy=false
        } catch(e:Exception){complete("启动失败：${e.message}")}
    }
    fun disconnect() {
        intentional=true
        Workspace.busy=true
        closeHostKeyBridge()
        val running=hasProcess()
        session?.requestStop()
        if(!running)stopSelf()
    }
    fun fail(reason:String) {
        failureReason=reason
        Workspace.keyboardState.hide()
        val running=hasProcess()
        session?.requestStop()
        if(!running)complete(reason)
    }
    private fun hasProcess()=session?.let{it.isRunning && it.pid>0}==true
    private fun complete(reason:String) {
        if(Workspace.owner!==this)return
        closeHostKeyBridge()
        keepAlive.close()
        Workspace.keyboardState.hide()
        if(!intentional && Workspace.owner===this) {
            Workspace.attempt=Workspace.attempt.finish(generation,reason)
            Workspace.status=reason
        }
        // Enable reconnect only after service resources have been released.
        Workspace.busy=true
        if(destroyed)releaseOwnership() else stopSelf()
    }
    override fun onDestroy(){
        destroyed=true
        closeHostKeyBridge()
        settings.preferences.unregisterOnSharedPreferenceChangeListener(settingsListener)
        keepAlive.close()
        if(Workspace.owner===this) {
            if(!intentional && Workspace.attempt.generation==generation && Workspace.attempt.phase==ConnectionPhase.RUNNING) {
                Workspace.attempt=Workspace.attempt.finish(generation,"连接服务已停止")
                Workspace.keyboardState.hide()
            }
            val running=hasProcess()
            session?.requestStop()
            if(running)Workspace.busy=true else releaseOwnership()
        }
        super.onDestroy()
    }
    private fun releaseOwnership() {
        session=null
        if(Workspace.owner!==this)return
        Workspace.owner=null
        Workspace.busy=false
        Workspace.pending=null
    }
}

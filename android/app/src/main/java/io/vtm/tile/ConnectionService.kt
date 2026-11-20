package io.vtm.tile

import android.app.*
import android.content.*
import androidx.compose.runtime.*
import android.os.Handler
import android.os.Looper

/** Display metadata captured from the profile used to start this connection. */
data class Profile(val name:String,val host:String,val port:Int,val user:String,val remotePin:String="",val jumpHost:SshJumpHost?=null,val remoteVtmPath:String="") {
    companion object {
        fun from(profile:LocalProfile)=Profile(profile.name,profile.host,profile.port,profile.user,profile.remotePin,profile.jumpHost.takeIf{profile.jumpEnabled},profile.remoteVtmPath)
    }
    fun pinLabel()=remotePin.ifBlank { "默认会话（未指定 pin）" }
    fun vtmPathLabel()=remoteVtmPath.ifBlank { "默认（vtm-tile）" }
}
object Workspace {
    var local by mutableStateOf(false)
    var pending:((ConnectionService)->Unit)?=null
    internal var stage by mutableStateOf(ConnectionStage.CONNECTING)
    var status by mutableStateOf("尚未连接")
    // connected means the interactive terminal is available, not that SSH authenticated.
    var connected by mutableStateOf(false)
    var profile by mutableStateOf<Profile?>(null)
    var busy by mutableStateOf(false)
    internal var authentication by mutableStateOf<AuthenticationRequest?>(null)
    internal var direct by mutableStateOf<DirectVtConnection?>(null)
    var revision by mutableIntStateOf(0)
    internal var hostKeyRequest by mutableStateOf<HostKeyRequest?>(null)
    var keyboardState=WorkspaceKeyboardState()
    internal var attempt by mutableStateOf(ConnectionAttempt())
    internal var owner:ConnectionService?=null
    internal var taskId:Int?=null
        private set
    fun connect(context:Context,profile:LocalProfile) {
        if(busy || owner!=null)return
        stage=ConnectionStage.CONNECTING
        attempt=attempt.start(profile)
        busy=true;local=true;connected=false
        pending={it.connectSsh(profile)}
        try {context.startForegroundService(Intent(context,ConnectionService::class.java))}
        catch(e:Exception){pending=null;busy=false;attempt=attempt.finish(attempt.generation,"启动失败：${e.message}");status=attempt.reason.orEmpty()}
    }
    fun disconnect(context:Context) {
        val service=owner
        clearSession()
        if(service!=null)service.disconnect()
        else context.stopService(Intent(context,ConnectionService::class.java))
    }
    /** A new task must not revive a completed workspace from the cached process. */
    internal fun freshTask() {
        if(owner==null && pending==null)clearSession()
    }
    internal fun enterTask(id:Int,restored:Boolean) {
        if(taskId!=null && taskId!=id) {
            clearSession()
            owner?.disconnect()
        }
        taskId=id
        if(!restored)freshTask()
    }
    internal fun removeTask(id:Int) {
        if(taskId!=id)return
        taskId=null
        clearSession()
        owner?.disconnect()
    }
    internal fun clearSession() {
        hostKeyRequest?.answer(false);hostKeyRequest=null
        keyboardState.hide()
        attempt=attempt.cancel()
        pending=null
        authentication?.answer(null);authentication=null
        connected=false;profile=null;direct=null;local=false
        stage=ConnectionStage.CONNECTING;status="尚未连接"
        busy=owner!=null
    }
}
class ConnectionService:Service() {
    private var ssh: SshConnection? = null
    private var direct: DirectVtConnection? = null
    private var intentional = false
    private var generation = 0L
    private var stopping = false
    private var failureReason: String? = null
    private var workspaceTaskId:Int?=null
    private val main = Handler(Looper.getMainLooper())
    private val cleanup=ConnectionCleanup {close->
        Thread(close,"connection-cleanup").apply {isDaemon=true;start()}
    }
    private fun ownsAttempt() = Workspace.owner === this && Workspace.attempt.generation == generation
    private fun current() = ownsAttempt() && !stopping && failureReason==null
    private fun clearPrompts() {
        if(Workspace.owner!==this)return
        Workspace.authentication?.answer(null)
        Workspace.authentication = null
        Workspace.hostKeyRequest?.answer(false)
        Workspace.hostKeyRequest = null
    }
    private lateinit var settings:WorkspaceSettingsStore
    private lateinit var keepAlive:ConnectionKeepAlive
    private val settingsListener=SharedPreferences.OnSharedPreferenceChangeListener{_,key->
        if(key=="keepAlive")syncKeepAlive()
    }
    override fun onCreate() {
        super.onCreate()
        Workspace.owner=this
        workspaceTaskId=Workspace.taskId
        settings=WorkspaceSettingsStore(this)
        val lock=getSystemService(android.os.PowerManager::class.java)
            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK,"vtm-tile:connection")
        lock.setReferenceCounted(false)
        keepAlive=ConnectionKeepAlive({lock.acquire()},{if(lock.isHeld)lock.release()})
        settings.preferences.registerOnSharedPreferenceChangeListener(settingsListener)
    }
    private fun syncKeepAlive()=keepAlive.update(settings.load().keepAlive,ssh!=null)
    override fun onBind(i:Intent?)=null
    override fun onStartCommand(i:Intent?,flags:Int,id:Int):Int {
        if(i?.action=="disconnect"){Workspace.disconnect(this);return START_NOT_STICKY}
        if(stopping || (Workspace.pending==null && ssh==null)){stopSelf();return START_NOT_STICKY}
        generation=Workspace.attempt.generation
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("connection","工作区",NotificationManager.IMPORTANCE_LOW))
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        val stop=PendingIntent.getService(this,1,Intent(this,ConnectionService::class.java).setAction("disconnect"),PendingIntent.FLAG_IMMUTABLE)
        startForeground(1,Notification.Builder(this,"connection").setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("VTM Tile · SSH 连接").setContentText("连接工作区").setContentIntent(open).addAction(Notification.Action.Builder(null,"断开",stop).build()).setOngoing(true).build())
        Workspace.pending?.also {Workspace.pending=null;it(this)}
        if(ssh==null && Workspace.attempt.phase!=ConnectionPhase.FINISHED)stopSelf()
        return START_NOT_STICKY
    }
    fun connectSsh(profile: LocalProfile) {
        if (ssh != null || stopping || failureReason!=null) return
        generation = Workspace.attempt.generation
        Workspace.keyboardState = WorkspaceKeyboardState()
        try {
            LocalConnection.unavailable(this)?.let { error(it) }
            val directConnection = DirectVtConnection(
                changed = {
                    if (current()) {
                        ssh?.markActive()
                        Workspace.status = "DirectVT 工作区"
                        Workspace.stage = ConnectionStage.ACTIVE
                        Workspace.connected = true
                        Workspace.busy = false
                        Workspace.revision++
                    }
                },
                failed = { reason -> if (current()) fail(reason) },
                copy = { text -> if(current())getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("工作区", text)) },
                readClipboard = { if(current())getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty() else "" }
            )
            direct = directConnection
            Workspace.direct = directConnection
            Workspace.profile = Profile.from(profile)
            ssh = SshConnection(
                profile, java.io.File(filesDir, "ssh"), LocalProfileStore(java.io.File(filesDir, "local-profiles")).keyFile(profile),
                jumpKey = LocalProfileStore(java.io.File(filesDir, "local-profiles")).keyFile(profile,true),
                stage = { value -> main.post { if(current()) Workspace.stage=value } },
                status = { message -> main.post { if (current()) Workspace.status = message } },
                authenticate = { request ->
                    main.post { if (current()) { Workspace.stage=ConnectionStage.AUTHENTICATION; Workspace.authentication = request } else request.answer(null) }
                    try { request.await() } finally { main.post { if (Workspace.authentication === request) Workspace.authentication = null } }
                },
                trust = { info ->
                    val request = HostKeyRequest(info)
                    main.post { if (current()) { Workspace.stage=ConnectionStage.HOST_KEY; Workspace.hostKeyRequest = request } else request.answer(false) }
                    try { request.await() } finally { main.post { if (Workspace.hostKeyRequest === request) Workspace.hostKeyRequest = null } }
                },
                opened = { input, output -> directConnection.start(input, output) },
                finished = { result -> main.post { complete(result.describe(failureReason)) } }
            ).also { it.start() }
            syncKeepAlive()
        } catch (error: Exception) {
            complete("启动失败：${error.message}")
        }
    }

    fun disconnect() {
        intentional = true
        shutdown()
    }

    override fun onTaskRemoved(rootIntent:Intent?) {
        if(Workspace.owner===this) {
            val task=workspaceTaskId
            if(task!=null)Workspace.removeTask(task) else Workspace.disconnect(this)
        } else disconnect()
        super.onTaskRemoved(rootIntent)
    }

    fun fail(reason: String) {
        if (!current()) return
        if (failureReason == null) failureReason = reason
        Workspace.status = reason
        clearPrompts()
        val awaitingResult=ssh!=null
        closeResources()
        if (!awaitingResult) complete(reason)
    }

    private fun complete(reason: String) {
        if (!ownsAttempt() || stopping) return
        clearPrompts()
        Workspace.direct = null
        Workspace.connected = false
        Workspace.keyboardState.hide()
        if (!intentional) {
            Workspace.attempt = Workspace.attempt.finish(generation, reason)
            Workspace.status = reason
        }
        Workspace.busy = true
        shutdown()
    }

    private fun closeResources() {
        val oldSsh=ssh
        val oldDirect=direct
        ssh=null;direct=null
        keepAlive.close()
        cleanup.close(oldSsh,oldDirect)
    }

    private fun shutdown() {
        if(stopping)return
        stopping=true
        clearPrompts()
        if(Workspace.owner===this)Workspace.busy=true
        closeResources()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopping = true
        if (!intentional && failureReason == null) failureReason = "连接服务已停止"
        settings.preferences.unregisterOnSharedPreferenceChangeListener(settingsListener)
        clearPrompts()
        closeResources()
        if (ownsAttempt() && !intentional) {
            Workspace.attempt = Workspace.attempt.finish(generation, failureReason ?: "连接服务已停止")
            Workspace.status=Workspace.attempt.reason.orEmpty()
        }
        if(Workspace.owner===this) {
            Workspace.direct=null
            Workspace.connected=false
            Workspace.keyboardState.hide()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        releaseOwnership()
        super.onDestroy()
    }

    private fun releaseOwnership() {
        if (Workspace.owner !== this) return
        Workspace.owner = null
        Workspace.busy = false
        Workspace.pending = null
    }
}

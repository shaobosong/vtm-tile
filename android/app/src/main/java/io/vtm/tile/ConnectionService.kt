package io.vtm.tile

import android.app.*
import android.content.*
import androidx.compose.runtime.*
import android.os.Handler
import android.os.Looper

/** Display metadata captured from the profile used to start this connection. */
data class Profile(val name:String,val host:String,val port:Int,val user:String,val remotePin:String="") {
    companion object {
        fun from(profile:LocalProfile)=Profile(profile.name,profile.host,profile.port,profile.user,profile.remotePin)
    }
    fun pinLabel()=remotePin.ifBlank { "默认会话（未指定 pin）" }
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
        hostKeyRequest?.answer(false);hostKeyRequest=null
        keyboardState.hide()
        attempt=attempt.cancel()
        pending=null
        authentication?.answer(null);authentication=null
        connected=false;profile=null
        if(owner!=null)owner?.disconnect() else busy=false
    }
}
class ConnectionService:Service() {
    private var ssh: SshConnection? = null
    private var direct: DirectVtConnection? = null
    private var intentional = false
    private var generation = 0L
    private var destroyed = false
    private var failureReason: String? = null
    private val main = Handler(Looper.getMainLooper())
    private fun current() = Workspace.owner === this && Workspace.attempt.generation == generation
    private fun clearPrompts() {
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
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("connection","工作区",NotificationManager.IMPORTANCE_LOW))
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        val stop=PendingIntent.getService(this,1,Intent(this,ConnectionService::class.java).setAction("disconnect"),PendingIntent.FLAG_IMMUTABLE)
        startForeground(1,Notification.Builder(this,"connection").setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("VTM Tile · SSH 连接").setContentText("连接工作区").setContentIntent(open).addAction(Notification.Action.Builder(null,"断开",stop).build()).setOngoing(true).build())
        Workspace.pending?.also {Workspace.pending=null;it(this)}
        if(ssh==null && Workspace.attempt.phase!=ConnectionPhase.FINISHED)stopSelf()
        return START_NOT_STICKY
    }
    fun connectSsh(profile: LocalProfile) {
        if (ssh != null) return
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
                copy = { text -> getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("工作区", text)) },
                readClipboard = { getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty() }
            )
            direct = directConnection
            Workspace.direct = directConnection
            Workspace.profile = Profile.from(profile)
            ssh = SshConnection(
                profile, java.io.File(filesDir, "ssh"), LocalProfileStore(java.io.File(filesDir, "local-profiles")).keyFile(profile),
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
        clearPrompts()
        Workspace.busy = true
        ssh?.close()
        direct?.close()
        if (ssh == null) complete("已断开连接")
    }

    fun fail(reason: String) {
        if (!current()) return
        if (failureReason == null) failureReason = reason
        Workspace.status = reason
        clearPrompts()
        ssh?.close()
        direct?.close()
        if (ssh == null) complete(reason)
    }

    private fun complete(reason: String) {
        direct?.close()
        direct = null
        ssh = null
        if (Workspace.owner !== this) return
        clearPrompts()
        Workspace.direct = null
        Workspace.keyboardState.hide()
        keepAlive.close()
        if (!intentional && current()) {
            Workspace.attempt = Workspace.attempt.finish(generation, reason)
            Workspace.status = reason
        }
        Workspace.busy = true
        if (destroyed) releaseOwnership() else stopSelf()
    }

    override fun onDestroy() {
        destroyed = true
        if (!intentional && failureReason == null) failureReason = "连接服务已停止"
        settings.preferences.unregisterOnSharedPreferenceChangeListener(settingsListener)
        clearPrompts()
        keepAlive.close()
        ssh?.close()
        direct?.close()
        if (Workspace.owner === this && !intentional && current()) {
            Workspace.attempt = Workspace.attempt.finish(generation, "连接服务已停止")
        }
        if (ssh == null) releaseOwnership()
        super.onDestroy()
    }

    private fun releaseOwnership() {
        if (Workspace.owner !== this) return
        Workspace.owner = null
        Workspace.busy = false
        Workspace.pending = null
    }
}

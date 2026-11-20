package io.vtm.tile

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

data class LocalEnv(val name:String="",val value:String="")
data class SshJumpHost(val host:String="",val user:String="",val port:Int=22,val keyAuth:Boolean=false)
data class LocalProfile(
    val id:String=UUID.randomUUID().toString(), val name:String="新配置集",
    val directory:String="", val environment:List<LocalEnv> = emptyList(),
    val script:String="", val config:String="",
    val host:String="",val user:String="",val port:Int=22,val remotePin:String="",val keyAuth:Boolean=false,
    val jumpEnabled:Boolean=false,val jumpHost:SshJumpHost=SshJumpHost(),
    val remoteVtmPath:String=""
) {
    fun targetLabel()=if(host.isBlank())"待填写 SSH 目标" else "$user@$host" + if(port==22)"" else ":$port"
    fun duplicate()=copy(id=UUID.randomUUID().toString(),name="$name 副本",environment=environment.toList())
    fun errors():Map<String,String> = buildMap {
        if(name.isBlank())put("name","配置名称不能为空")
        if(!id.matches(Regex("[a-zA-Z0-9-]{1,80}")))put("name","配置标识无效")
        val reserved=setOf("HOME","PREFIX","TMPDIR","XDG_CONFIG_HOME","VTM_CONFIG")
        if(environment.any { !it.name.matches(Regex("[a-zA-Z_][a-zA-Z0-9_]*")) })put("environment","环境变量名称只能包含字母、数字、下划线，且不能以数字开头")
        else if(environment.any { it.name in reserved })put("environment","HOME、PREFIX、TMPDIR、XDG_CONFIG_HOME、VTM_CONFIG 由应用管理")
        else if(environment.map{it.name}.distinct().size!=environment.size)put("environment","环境变量名称不能重复")
        if(environment.any { '\u0000' in it.value })put("environment","环境变量值不能包含空字符")
        if('\u0000' in directory)put("directory","工作目录不能包含空字符")
        if('\u0000' in script)put("script","启动脚本不能包含空字符")
        if('\u0000' in config)put("config","VTM 配置不能包含空字符")
    }
    fun connectionErrors():Map<String,String> = errors()+buildMap {
        if(host.isBlank() || host.startsWith("-") || host.any{it.isWhitespace() || it=='\u0000' || it=='/'})put("host","请输入有效的服务器地址")
        if(user.isBlank() || user.any{it.isWhitespace() || it=='\u0000'})put("user","请输入用户名")
        if(port !in 1..65535)put("port","端口应在 1–65535 之间")
        if(jumpEnabled) {
            if(jumpHost.host.isBlank() || jumpHost.host.startsWith("-") || jumpHost.host.any{it.isWhitespace() || it=='\u0000' || it=='/'})put("jumpHost","请输入有效的跳板机地址")
            if(jumpHost.user.isBlank() || jumpHost.user.any{it.isWhitespace() || it=='\u0000'})put("jumpUser","请输入跳板机用户名")
            if(jumpHost.port !in 1..65535)put("jumpPort","端口应在 1–65535 之间")
        }
        if(remotePin.isNotEmpty() && !remotePin.matches(Regex("[A-Za-z0-9_.-]+")))put("remotePin","会话标识只能包含字母、数字、点、下划线和短横线")
        if(remoteVtmPath.any{it=='\u0000' || it=='\r' || it=='\n'})put("remoteVtmPath","路径不能包含空字符或换行")
        else if(!remoteVtmPath.isBlank() && !remoteVtmPath.startsWith("/"))put("remoteVtmPath","请填写可执行文件的绝对路径，或留空")
    }
    fun workingDirectory(home:File):File {
        val requested=if(directory.isBlank())home else File(directory).let{if(it.isAbsolute)it else File(home,directory)}
        return requested.canonicalFile.also { require(it.isDirectory && it.canRead() && it.canExecute()) {"工作目录不存在或不可访问：$it"} }
    }
    companion object { fun default()=LocalProfile(id="default",name="新 SSH 连接") }
}
data class LocalProfiles(val items:List<LocalProfile>,val selectedId:String) {
    val selected get()=items.firstOrNull{it.id==selectedId} ?: items.first()
}

/** Local-only storage; does not modify HOME or remote SSH profiles. */
class LocalProfileStore(private val root:File) {
    private val data get()=File(root,"profiles.json")
    fun load():LocalProfiles = runCatching {
        val json=JSONObject(data.readText())
        val entries=json.getJSONArray("items")
        val profiles=(0 until entries.length()).mapNotNull { index -> runCatching {
            val o=entries.getJSONObject(index);val env=o.getJSONArray("environment")
            LocalProfile(o.getString("id"),o.getString("name"),o.optString("directory"),
                (0 until env.length()).map {val e=env.getJSONObject(it);LocalEnv(e.getString("name"),e.getString("value"))},o.optString("script"),o.optString("config"),o.optString("host"),o.optString("user"),o.optInt("port",22),o.optString("remotePin"),o.optBoolean("keyAuth",false))
                .copy(remoteVtmPath=o.optString("remoteVtmPath"),jumpEnabled=o.optBoolean("jumpEnabled",false),jumpHost=o.optJSONObject("jumpHost")?.let{j->SshJumpHost(j.optString("host"),j.optString("user"),j.optInt("port",22),j.optBoolean("keyAuth",false))} ?: SshJumpHost())
                .also{require(it.errors().isEmpty())}
        }.getOrNull() }.distinctBy{it.id}
        require(profiles.isNotEmpty())
        LocalProfiles(profiles,json.optString("selectedId")).let{it.copy(selectedId=it.selected.id)}
    }.getOrElse { LocalProfiles(listOf(LocalProfile.default()),"default") }
    private fun write(state:LocalProfiles):LocalProfiles {
        require(root.isDirectory || root.mkdirs()) {"无法创建配置目录"}
        val json=JSONObject().put("selectedId",state.selectedId).put("items",JSONArray().also { a-> state.items.forEach{p->
            a.put(JSONObject().put("id",p.id).put("name",p.name).put("directory",p.directory).put("script",p.script).put("config",p.config).put("host",p.host).put("user",p.user).put("port",p.port).put("remotePin",p.remotePin).put("keyAuth",p.keyAuth).put("remoteVtmPath",p.remoteVtmPath)
                .put("jumpEnabled",p.jumpEnabled).put("jumpHost",JSONObject().put("host",p.jumpHost.host).put("user",p.jumpHost.user).put("port",p.jumpHost.port).put("keyAuth",p.jumpHost.keyAuth))
                .put("environment",JSONArray().also{env->p.environment.forEach{env.put(JSONObject().put("name",it.name).put("value",it.value))}}))
        } })
        val pending=File(root,"profiles.tmp");pending.writeText(json.toString(),Charsets.UTF_8)
        Files.move(pending.toPath(),data.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE)
        return state
    }
    fun save(profile:LocalProfile):LocalProfiles {
        require(profile.errors().isEmpty()) {profile.errors().values.joinToString("；")}
        val state=load();val exists=state.items.any{it.id==profile.id}
        return write(LocalProfiles(if(exists)state.items.map{if(it.id==profile.id)profile else it} else state.items+profile,profile.id))
    }
    fun select(id:String):LocalProfiles {val state=load();require(state.items.any{it.id==id});return write(state.copy(selectedId=id))}
    fun delete(id:String):LocalProfiles {
        val state=load();require(state.items.size>1){"最后一套配置不能删除，可恢复默认"}
        val remaining=state.items.filterNot{it.id==id}
        val updated=write(LocalProfiles(remaining,if(state.selectedId==id)remaining.first().id else state.selectedId))
        // Delete only the corresponding generated config, never the shared HOME.
        if(id.matches(Regex("[a-zA-Z0-9-]{1,80}"))) {File(root,"config/$id.xml").delete();File(root,"keys/$id.key").delete();File(root,"keys/$id.jump.key").delete()}
        return updated
    }
    fun keyFile(profile:LocalProfile,jump:Boolean=false):File {require(profile.id.matches(Regex("[a-zA-Z0-9-]{1,80}")));return File(root,"keys/${profile.id}${if(jump)".jump" else ""}.key")}
    fun saveKey(profile:LocalProfile,bytes:ByteArray,jump:Boolean=false) {
        require(bytes.isNotEmpty() && bytes.size<=1024*1024){"私钥大小应在 1 B 到 1 MB 之间"}
        val file=keyFile(profile,jump);require(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs())
        file.writeBytes(bytes);file.setReadable(false,false);file.setWritable(false,false);file.setReadable(true,true);file.setWritable(true,true)
    }
    fun removeKey(profile:LocalProfile,jump:Boolean=false){keyFile(profile,jump).delete()}
    fun copyProfile(profile:LocalProfile):LocalProfiles {
        val copy=profile.duplicate()
        for(jump in listOf(false,true)) {val key=keyFile(profile,jump);if(key.isFile)saveKey(copy,key.readBytes(),jump)}
        return save(copy)
    }
    fun configFile(profile:LocalProfile):File? {
        require(profile.errors().isEmpty())
        if(profile.config.isBlank())return null
        val folder=File(root,"config");require(folder.isDirectory || folder.mkdirs())
        return File(folder,"${profile.id}.xml").also{it.writeText(profile.config,Charsets.UTF_8)}
    }
}

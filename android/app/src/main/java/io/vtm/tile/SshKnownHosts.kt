package io.vtm.tile

import com.jcraft.jsch.*
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Base64

internal class SshKnownHosts private constructor(
    private val file: File,
    private val host: String,
    private val port: Int,
    private val trust: (HostKeyInfo) -> Boolean,
    private val repository: HostKeyRepository
) : HostKeyRepository by repository {
    constructor(file: File, host: String, port: Int, trust: (HostKeyInfo) -> Boolean) :
        this(file, host, port, trust, JSch().apply {
            setKnownHosts(ByteArrayInputStream(if (file.isFile) file.readBytes() else byteArrayOf()))
        }.hostKeyRepository)

    @Synchronized override fun check(name: String, bytes: ByteArray): Int {
        val encoded = Base64.getEncoder().encodeToString(bytes)
        val matching = repository.getHostKey(name, null).orEmpty()
        check(matching.none { it.marker == "@cert-authority" }) { "此主机的 CA 信任记录暂不受支持" }
        check(matching.none { it.marker == "@revoked" && it.key == encoded }) { "服务器主机密钥已撤销" }
        when (repository.check(name, bytes)) {
            HostKeyRepository.OK -> return HostKeyRepository.OK
            HostKeyRepository.CHANGED -> error("服务器主机密钥已变化，请核对服务器身份")
        }
        val candidate = HostKey(name, bytes)
        val fingerprint = "SHA256:" + Base64.getEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes))
        check(trust(HostKeyInfo(host, port, candidate.type, fingerprint))) { "已取消主机身份确认" }
        val existing = if (file.isFile) file.readBytes() else byteArrayOf()
        check(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs())
        val pending = File.createTempFile("known-hosts-", ".tmp", file.parentFile)
        try {
            pending.setReadable(false, false)
            pending.setWritable(false, false)
            pending.setReadable(true, true)
            pending.setWritable(true, true)
            pending.outputStream().use {
                it.write(existing)
                if (existing.isNotEmpty() && existing.last() != '\n'.code.toByte()) it.write('\n'.code)
                it.write("$name ${candidate.type} $encoded\n".toByteArray(Charsets.UTF_8))
            }
            Files.move(pending.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally { pending.delete() }
        repository.add(candidate, null)
        return HostKeyRepository.OK
    }
}

package io.vtm.tile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID

/** Imports immutable, bounded PNG assets so undo history can retain previous images. */
internal class TrackpadCursorImages(context: Context) {
    private val resolver = context.contentResolver
    private val directory = File(context.filesDir, "trackpad-cursors")
    fun file(id: String?): File? = id?.takeIf { TrackpadSettings.CURSOR_IMAGE_ID.matches(it) }?.let { File(directory, it) }

    private fun decode(source: ImageDecoder.Source): Bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        require(info.mimeType in setOf("image/png", "image/webp", "image/jpeg")) { "请选择 PNG、WebP 或 JPEG 图片" }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val ratio = minOf(1f, 512f / maxOf(info.size.width, info.size.height))
        decoder.setTargetSize((info.size.width * ratio).toInt().coerceAtLeast(1), (info.size.height * ratio).toInt().coerceAtLeast(1))
    }

    fun import(uri: Uri): String {
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(output.size() + count <= MAX_BYTES) { "图片不能超过 10 MiB" }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } ?: error("无法读取图片")
        val bitmap = decode(ImageDecoder.createSource(ByteBuffer.wrap(bytes)))
        val id = "${UUID.randomUUID()}.png"
        val target = file(id)!!
        try {
            check(directory.isDirectory || directory.mkdirs()) { "无法创建光标目录" }
            target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            return id
        } catch (error: Exception) {
            target.delete(); throw error
        } finally { bitmap.recycle() }
    }

    fun load(id: String?): Bitmap? = file(id)?.takeIf { it.isFile }?.let { file ->
        runCatching { decode(ImageDecoder.createSource(file)) }.getOrNull()
    }
    fun delete(id: String?) { file(id)?.delete() }
    fun prune(keep: String?) = prune(setOfNotNull(keep))
    fun prune(keep: Set<String>) { directory.listFiles()?.filter { it.name !in keep && file(it.name) != null }?.forEach { it.delete() } }

    companion object { const val MAX_BYTES = 10 * 1024 * 1024 }
}

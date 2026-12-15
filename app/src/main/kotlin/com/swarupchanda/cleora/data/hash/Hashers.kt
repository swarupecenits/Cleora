package com.swarupchanda.cleora.data.hash

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import com.swarupchanda.cleora.domain.hash.PerceptualHash
import com.swarupchanda.cleora.domain.util.Hex
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.zip.CRC32
import javax.inject.Inject
import javax.inject.Singleton

/** Content fingerprints computed from file bytes. */
@Singleton
class ContentHasher @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val resolver get() = context.contentResolver

    /** Full SHA-256 of the file, or null when it cannot be read. Cancellable between chunks. */
    suspend fun sha256(uri: Uri): String? {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER)
        return try {
            resolver.openInputStream(uri)?.use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
                Hex.encode(digest.digest())
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Cheap fingerprint from the first and last 64 KB plus the size. Files that differ here cannot be
     * identical, so the full hash is only computed for files that still collide.
     */
    fun headTail(uri: Uri, size: Long): Long? = try {
        resolver.openFileDescriptor(uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                // CRC32, not CRC32C: CRC32C only exists on Android 14 and newer.
                val crc = CRC32()
                val buffer = ByteBuffer.allocate(EDGE)
                fun readAt(position: Long) {
                    buffer.clear()
                    var offset = position
                    while (buffer.hasRemaining()) {
                        val n = channel.read(buffer, offset)
                        if (n <= 0) break
                        offset += n
                    }
                    buffer.flip()
                    crc.update(buffer)
                }
                readAt(0)
                if (size > EDGE) readAt(maxOf(EDGE.toLong(), size - EDGE))
                (crc.value shl 32) xor (size and 0xFFFFFFFFL)
            }
        }
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val BUFFER = 256 * 1024
        const val EDGE = 64 * 1024
    }
}

/** Perceptual (visual) fingerprints computed from small system thumbnails. */
@Singleton
class PerceptualHasher @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val resolver get() = context.contentResolver

    fun hash(uri: Uri): Long? {
        var thumb: Bitmap? = null
        var small: Bitmap? = null
        return try {
            thumb = resolver.loadThumbnail(uri, Size(THUMB, THUMB), null)
            val software = if (thumb.config == Bitmap.Config.HARDWARE) thumb.copy(Bitmap.Config.ARGB_8888, false) else thumb
            small = Bitmap.createScaledBitmap(software, PerceptualHash.SAMPLE_SIZE, PerceptualHash.SAMPLE_SIZE, true)
            if (software !== thumb && software !== small) software.recycle()
            val pixels = IntArray(PerceptualHash.SAMPLE_SIZE * PerceptualHash.SAMPLE_SIZE)
            small.getPixels(pixels, 0, PerceptualHash.SAMPLE_SIZE, 0, 0, PerceptualHash.SAMPLE_SIZE, PerceptualHash.SAMPLE_SIZE)
            PerceptualHash.pHash(PerceptualHash.lumaFromArgb(pixels))
        } catch (_: Exception) {
            null
        } finally {
            if (small != null && small !== thumb) small.recycle()
            thumb?.recycle()
        }
    }

    private companion object {
        const val THUMB = 96
    }
}

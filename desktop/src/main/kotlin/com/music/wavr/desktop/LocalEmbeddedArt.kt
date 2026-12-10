package com.music.wavr.desktop

import com.music.wavr.desktop.storage.DesktopPaths
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale

/**
 * The cover embedded in a local audio file, extracted once and cached as an
 * image file Coil/Skia can draw like any other artwork.
 *
 * Desktop local import used to set `thumbnailUrl = null` for every file, so
 * a local track showed the gradient tile in the library, the queue and the
 * player however good the picture inside the file was. The phone reads the
 * same tags through MediaMetadataRetriever/EmbeddedArt; this is the JVM
 * twin, bounded to the tag regions (ID3v2 APIC, FLAC PICTURE, MP4 covr,
 * Ogg/Opus METADATA_BLOCK_PICTURE) so importing a folder never reads whole
 * tracks. A folder cover (`cover.jpg` and friends) is the fallback, as
 * MediaStore does on the phone. Anything unparseable reads as absent — a
 * missing cover must never fail an import.
 */
object LocalEmbeddedArt {

    private const val MAX_PICTURE_BYTES = 8 * 1024 * 1024
    private const val MAX_TAG_BYTES = 16 * 1024 * 1024
    private val folderCovers = listOf(
        "cover.jpg", "cover.png", "cover.webp",
        "folder.jpg", "folder.png", "front.jpg", "front.png",
        "album.jpg", "album.png", "albumart.jpg",
    )

    /**
     * A `file:` URI for [file]'s own cover, or null when it has none.
     * Cache hits are one `exists()` check, so this is cheap enough for the
     * player's artwork lookup; a miss walks the tag region once.
     */
    fun coverUriFor(file: File): String? {
        if (!file.isFile) return null
        val cached = cacheFileFor(file)
        if (cached.isFile && cached.length() > 0) return cached.toURI().toString()
        val picture = runCatching { extract(file) }.getOrNull()
        if (picture != null && picture.isNotEmpty()) {
            val written = runCatching {
                cached.parentFile?.mkdirs()
                cached.writeBytes(picture)
                cached
            }.getOrNull()
            if (written != null) return written.toURI().toString()
        }
        val folder = file.parentFile ?: return null
        val cover = folderCovers.firstNotNullOfOrNull { name ->
            folder.listFiles()?.firstOrNull { it.isFile && it.name.equals(name, ignoreCase = true) }
        }
        return cover?.toURI()?.toString()
    }

    private fun cacheFileFor(file: File): File {
        val key = "${file.absolutePath}|${file.length()}|${file.lastModified()}"
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(Locale.ROOT, it) }
            .take(32)
        return File(DesktopPaths.cacheDir, "embedded_art/$hash.img")
    }

    private fun extract(file: File): ByteArray? = RandomAccessFile(file, "r").use { raf ->
        val magic = raf.readAt(0, 12) ?: return null
        when {
            magic.startsWith("ID3") -> id3(raf, magic)
            magic.startsWith("fLaC") -> flac(raf)
            magic.copyOfRange(4, 8).contentEquals("ftyp".toByteArray()) -> mp4(raf)
            magic.startsWith("OggS") -> ogg(raf)
            else -> null
        }
    }

    // ── ID3v2 ────────────────────────────────────────────────────────────

    private fun id3(raf: RandomAccessFile, magic: ByteArray): ByteArray? {
        val version = magic[3].toInt() and 0xFF
        if (version !in 2..4) return null
        val tagSize = syncsafe(magic, 6)
        if (tagSize <= 0 || tagSize > MAX_TAG_BYTES) return null
        val tag = raf.readAt(10, tagSize) ?: return null
        var at = 0
        // Extended header (v2.3/v2.4 flag 0x40) sits before the frames.
        if (version >= 3 && (magic[5].toInt() and 0x40) != 0 && tag.size > 4) {
            at = if (version == 4) syncsafe(tag, 0) else 4 + u32(tag, 0)
            if (at < 0 || at >= tag.size) return null
        }
        while (at < tag.size) {
            val headerSize: Int
            val id: String
            val frameSize: Int
            if (version == 2) {
                if (at + 6 > tag.size) break
                id = String(tag, at, 3, Charsets.ISO_8859_1)
                frameSize = u24(tag, at + 3)
                headerSize = 6
            } else {
                if (at + 10 > tag.size) break
                id = String(tag, at, 4, Charsets.ISO_8859_1)
                frameSize = if (version == 4) syncsafe(tag, at + 4) else u32(tag, at + 4)
                headerSize = 10
            }
            if (id.isBlank() || id[0] == '\u0000') break
            if (frameSize < 0 || at + headerSize + frameSize > tag.size) break
            if (id == "APIC" || id == "PIC") {
                pictureFromApic(tag.copyOfRange(at + headerSize, at + headerSize + frameSize), version)
                    ?.let { return it }
            }
            at += headerSize + frameSize
        }
        return null
    }

    private fun pictureFromApic(payload: ByteArray, version: Int): ByteArray? {
        if (payload.isEmpty()) return null
        val encoding = payload[0].toInt() and 0xFF
        var at = 1
        if (version == 2) {
            at += 3 // image format, e.g. JPG
        } else {
            at = skipNull(payload, at, 1) ?: return null // MIME type
        }
        if (at >= payload.size) return null
        at++ // picture type
        at = skipNull(payload, at, if (encoding == 1 || encoding == 2) 2 else 1) ?: return null
        if (at >= payload.size) return null
        return payload.copyOfRange(at, payload.size).takeIf { it.size <= MAX_PICTURE_BYTES }
    }

    // ── FLAC ─────────────────────────────────────────────────────────────

    private fun flac(raf: RandomAccessFile): ByteArray? {
        var at = 4L
        while (at + 4 <= raf.length()) {
            val header = raf.readAt(at, 4) ?: return null
            val last = (header[0].toInt() and 0x80) != 0
            val type = header[0].toInt() and 0x7F
            val length = u24(header, 1)
            if (length < 0 || length > MAX_TAG_BYTES) return null
            if (type == 6) { // PICTURE
                val block = raf.readAt(at + 4, length) ?: return null
                flacPictureBytes(block)?.let { return it }
            }
            at += 4L + length
            if (last) break
        }
        return null
    }

    /** A FLAC PICTURE struct: type, MIME, description, geometry, then the image. */
    private fun flacPictureBytes(payload: ByteArray): ByteArray? {
        var at = 0
        fun u32be(): Int? {
            if (at + 4 > payload.size) return null
            val value = u32(payload, at); at += 4; return value
        }
        u32be() ?: return null // picture type
        val mimeLength = u32be() ?: return null
        if (mimeLength < 0 || at + mimeLength > payload.size) return null
        at += mimeLength
        val descriptionLength = u32be() ?: return null
        if (descriptionLength < 0 || at + descriptionLength > payload.size) return null
        at += descriptionLength
        repeat(4) { u32be() ?: return null } // width, height, depth, colours
        val dataLength = u32be() ?: return null
        if (dataLength <= 0 || dataLength > MAX_PICTURE_BYTES || at + dataLength > payload.size) return null
        return payload.copyOfRange(at, at + dataLength)
    }

    // ── MP4 ──────────────────────────────────────────────────────────────

    private data class Box(val start: Long, val end: Long)

    private fun mp4(raf: RandomAccessFile): ByteArray? {
        val moov = findBox(raf, 0, raf.length(), "moov") ?: return null
        val udta = findBox(raf, moov.start, moov.end, "udta") ?: return null
        val meta = findBox(raf, udta.start, udta.end, "meta") ?: return null
        // meta carries 4 bytes of version/flags before its children.
        val ilst = findBox(raf, meta.start + 4, meta.end, "ilst") ?: return null
        val covr = findBox(raf, ilst.start, ilst.end, "covr") ?: return null
        val data = findBox(raf, covr.start, covr.end, "data") ?: return null
        // data carries 8 bytes of type/locale before the image.
        val from = data.start + 8
        val length = data.end - from
        if (length <= 0 || length > MAX_PICTURE_BYTES) return null
        return raf.readAt(from, length.toInt())
    }

    private fun findBox(raf: RandomAccessFile, from: Long, until: Long, want: String): Box? {
        var at = from
        while (at + 8 <= until) {
            val header = raf.readAt(at, 16) ?: return null
            var size = u32(header, 0).toLong() and 0xFFFFFFFFL
            val type = String(header, 4, 4, Charsets.ISO_8859_1)
            var headerSize = 8L
            if (size == 1L) { // 64-bit size follows
                if (header.size < 16) return null
                size = u64(header, 8)
                headerSize = 16
            } else if (size == 0L) {
                size = until - at
            }
            if (size < headerSize || at + size > until) return null
            if (type == want) return Box(at + headerSize, at + size)
            at += size
        }
        return null
    }

    // ── Ogg Vorbis / Opus ────────────────────────────────────────────────

    private fun ogg(raf: RandomAccessFile): ByteArray? {
        // The comment header lives in the first pages; a bounded head read
        // is enough and keeps a huge file from being walked.
        val head = raf.readAt(0, minOf(raf.length(), MAX_TAG_BYTES.toLong()).toInt()) ?: return null
        val marker = "METADATA_BLOCK_PICTURE=".toByteArray(Charsets.ISO_8859_1)
        val at = indexOf(head, marker, ignoreCase = true)
        if (at < 0) return null
        var end = at + marker.size
        while (end < head.size && isBase64(head[end])) end++
        if (end <= at + marker.size) return null
        val decoded = runCatching {
            Base64.getDecoder().decode(head.copyOfRange(at + marker.size, end))
        }.getOrNull() ?: return null
        return flacPictureBytes(decoded)
    }

    private fun isBase64(byte: Byte): Boolean {
        val c = byte.toInt().toChar()
        return c.isLetterOrDigit() || c == '+' || c == '/' || c == '='
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray, ignoreCase: Boolean): Int {
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) {
                val a = haystack[i + j].toInt().toChar()
                val b = needle[j].toInt().toChar()
                if (if (ignoreCase) !a.equals(b, ignoreCase = true) else a != b) continue@outer
            }
            return i
        }
        return -1
    }

    // ── Bytes ────────────────────────────────────────────────────────────

    private fun RandomAccessFile.readAt(offset: Long, length: Int): ByteArray? {
        if (offset < 0 || length < 0 || offset >= length()) return null
        val wanted = minOf(length.toLong(), length() - offset).toInt()
        val bytes = ByteArray(wanted)
        seek(offset)
        readFully(bytes)
        return bytes
    }

    private fun ByteArray.startsWith(prefix: String): Boolean =
        size >= prefix.length && copyOfRange(0, prefix.length).contentEquals(prefix.toByteArray())

    private fun skipNull(payload: ByteArray, from: Int, width: Int): Int? {
        var at = from
        while (at + width <= payload.size) {
            val zero = (0 until width).all { payload[at + it] == 0.toByte() }
            at += width
            if (zero) return at
        }
        return null
    }

    private fun syncsafe(bytes: ByteArray, at: Int): Int {
        if (at + 4 > bytes.size) return -1
        return ((bytes[at].toInt() and 0x7F) shl 21) or
            ((bytes[at + 1].toInt() and 0x7F) shl 14) or
            ((bytes[at + 2].toInt() and 0x7F) shl 7) or
            (bytes[at + 3].toInt() and 0x7F)
    }

    private fun u32(bytes: ByteArray, at: Int): Int {
        if (at + 4 > bytes.size) return -1
        return ((bytes[at].toInt() and 0xFF) shl 24) or
            ((bytes[at + 1].toInt() and 0xFF) shl 16) or
            ((bytes[at + 2].toInt() and 0xFF) shl 8) or
            (bytes[at + 3].toInt() and 0xFF)
    }

    private fun u24(bytes: ByteArray, at: Int): Int {
        if (at + 3 > bytes.size) return -1
        return ((bytes[at].toInt() and 0xFF) shl 16) or
            ((bytes[at + 1].toInt() and 0xFF) shl 8) or
            (bytes[at + 2].toInt() and 0xFF)
    }

    private fun u64(bytes: ByteArray, at: Int): Long {
        var value = 0L
        for (i in 0 until 8) value = (value shl 8) or (bytes[at + i].toLong() and 0xFF)
        return value
    }
}

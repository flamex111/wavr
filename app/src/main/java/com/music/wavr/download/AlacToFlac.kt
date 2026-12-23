package com.music.wavr.download

import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import com.music.wavr.data.DebugLog as Log
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * ALAC downloads saved as FLAC (Spotishit 2.2.1 behaviour): the same
 * audio, in the container everything else in wavr already speaks.
 *
 * The transcode is decode-to-PCM plus a verbatim-subframe FLAC writer:
 * FLAC frames whose subframes carry the samples uncompressed. That is
 * legal FLAC (larger than compressed FLAC, bit-identical audio), needs
 * no native encoder, and cannot quietly alter a sample. The writer was
 * validated byte-for-byte against ffmpeg's decoder before porting.
 *
 * Only attempted when the device actually has an ALAC decoder
 * ([canDecode]); otherwise the download keeps its `.m4a` name, because
 * ALAC bytes in a file called `.flac` would be a lie no player forgives.
 */
object AlacToFlac {

    private const val TAG = "Wavr"
    private const val BLOCK_FRAMES = 4096

    fun canDecode(): Boolean = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals("audio/alac", ignoreCase = true) }
        }
    }.getOrDefault(false)

    /**
     * Decodes [input] (ALAC in MP4) and writes FLAC to [sink].
     * Throws on any failure; the caller decides what a failed download
     * means. Returns frames written.
     */
    fun transcode(input: File, sink: OutputStream): Long {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(input.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                val mime = candidate.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = candidate
                    break
                }
            }
            val trackFormat = format ?: error("No audio track in ALAC download")
            extractor.selectTrack(trackIndex)
            val sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                .coerceIn(1, 8)
            // Preserve 24-bit where the platform can hand it over packed;
            // otherwise 16-bit PCM. (A 24-bit ALAC saved through the
            // 16-bit path loses its low byte — logged, never hidden.)
            val sourceBits = runCatching {
                trackFormat.getInteger("bits-per-sample")
            }.getOrDefault(16)
            val use24 = sourceBits > 16 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val bitsPerSample = if (use24) 24 else 16
            if (sourceBits > bitsPerSample) {
                Log.w(TAG, "ALAC $sourceBits-bit saved as $bitsPerSample-bit FLAC (no packed-24 decoder path)")
            }
            if (use24) {
                trackFormat.setInteger(
                    MediaFormat.KEY_PCM_ENCODING,
                    android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED,
                )
            }
            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: "audio/alac"
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            val writer = VerbatimFlacWriter(sink, sampleRate, channels, bitsPerSample)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000L)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)
                        val size = if (buffer != null) {
                            extractor.readSampleData(buffer, 0)
                        } else {
                            -1
                        }
                        if (size < 0) {
                            codec.queueInputBuffer(
                                inIndex, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(
                                inIndex, 0, size,
                                extractor.sampleTime.coerceAtLeast(0L), 0,
                            )
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, 10_000L)
                if (outIndex >= 0) {
                    val buffer = codec.getOutputBuffer(outIndex)
                    if (buffer != null && info.size > 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        writer.writePcm(buffer.slice().order(ByteOrder.LITTLE_ENDIAN))
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        outputDone = true
                    }
                }
            }
            writer.finish()
            sink.flush()
            Log.d(TAG, "ALAC saved as FLAC: ${writer.framesWritten} frames, $sampleRate Hz, $channels ch, $bitsPerSample-bit")
            return writer.framesWritten
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    /**
     * Minimal FLAC writer: STREAMINFO plus verbatim-subframe frames.
     * Total samples and MD5 are left zero (both defined as "unknown" by
     * the format) because the count is not known until decoding ends
     * and the sink is not seekable.
     */
    private class VerbatimFlacWriter(
        private val sink: OutputStream,
        private val sampleRate: Int,
        private val channels: Int,
        private val bitsPerSample: Int,
    ) {
        var framesWritten = 0L
            private set

        // Interleaved samples for the block being filled, one Int per sample.
        private val block = IntArray(BLOCK_FRAMES * channels)
        private var blockFrames = 0
        private var headerWritten = false

        fun writePcm(buffer: ByteBuffer) {
            val bytesPerSample = bitsPerSample / 8
            while (buffer.remaining() >= bytesPerSample * channels) {
                for (channel in 0 until channels) {
                    block[blockFrames * channels + channel] = when (bitsPerSample) {
                        24 -> {
                            val b0 = buffer.get().toInt() and 0xFF
                            val b1 = buffer.get().toInt() and 0xFF
                            val b2 = buffer.get().toInt()
                            (b2 shl 16) or (b1 shl 8) or b0
                        }
                        else -> buffer.short.toInt()
                    }
                }
                blockFrames++
                if (blockFrames == BLOCK_FRAMES) flushBlock()
            }
        }

        fun finish() {
            if (!headerWritten) writeHeader()
            if (blockFrames > 0) flushBlock()
        }

        private fun writeHeader() {
            headerWritten = true
            sink.write("fLaC".toByteArray(Charsets.US_ASCII))
            val bits = BitWriter()
            bits.write(BLOCK_FRAMES, 16) // min blocksize
            bits.write(BLOCK_FRAMES, 16) // max blocksize
            bits.write(0, 24) // min framesize: unknown
            bits.write(0, 24) // max framesize: unknown
            bits.write(sampleRate, 20)
            bits.write(channels - 1, 3)
            bits.write(bitsPerSample - 1, 5)
            bits.write(0, 36) // total samples: unknown
            val streamInfo = bits.toByteArray() + ByteArray(16) // MD5: unset
            sink.write(byteArrayOf(0x80.toByte(), 0, 0, 34))
            sink.write(streamInfo)
        }

        private fun flushBlock() {
            if (!headerWritten) writeHeader()
            val frames = blockFrames
            val headerBits = BitWriter()
            headerBits.write(0x3FFE, 14) // sync
            headerBits.write(0, 1) // reserved
            headerBits.write(1, 1) // variable blocksize: coded sample number follows
            headerBits.write(0b0111, 4) // blocksize: 16-bit (frames - 1) at header end
            headerBits.write(0, 4) // sample rate: from STREAMINFO
            headerBits.write(channels - 1, 4)
            headerBits.write(0, 3) // sample size: from STREAMINFO
            headerBits.write(0, 1) // reserved
            var header = headerBits.toByteArray() +
                codedNumber(framesWritten) +
                byteArrayOf(((frames - 1) shr 8).toByte(), (frames - 1).toByte())
            header += crc8(header)

            val body = BitWriter()
            for (channel in 0 until channels) {
                body.write(0, 1) // subframe padding
                body.write(0b000001, 6) // verbatim subframe
                body.write(0, 1) // no wasted bits
                for (frame in 0 until frames) {
                    body.write(block[frame * channels + channel], bitsPerSample)
                }
            }
            val frame = header + body.toByteArray()
            sink.write(frame)
            val crc = crc16(frame)
            sink.write(byteArrayOf((crc shr 8).toByte(), crc.toByte()))
            framesWritten += frames
            blockFrames = 0
        }

        /** FLAC's UTF-8-style coded number (frame/sample number). */
        private fun codedNumber(value: Long): ByteArray {
            val n = value
            fun cont(shift: Int) = (0x80 or ((n shr shift) and 0x3F).toInt()).toByte()
            return when {
                n < 0x80 -> byteArrayOf(n.toByte())
                n < 0x800 -> byteArrayOf((0xC0 or (n shr 6).toInt()).toByte(), cont(0))
                n < 0x10000 -> byteArrayOf((0xE0 or (n shr 12).toInt()).toByte(), cont(6), cont(0))
                n < 0x200000 -> byteArrayOf(
                    (0xF0 or (n shr 18).toInt()).toByte(), cont(12), cont(6), cont(0),
                )
                n < 0x4000000 -> byteArrayOf(
                    (0xF8 or (n shr 24).toInt()).toByte(), cont(18), cont(12), cont(6), cont(0),
                )
                n < 0x80000000 -> byteArrayOf(
                    (0xFC or (n shr 30).toInt()).toByte(),
                    cont(24), cont(18), cont(12), cont(6), cont(0),
                )
                else -> byteArrayOf(
                    0xFE.toByte(), cont(30), cont(24), cont(18), cont(12), cont(6), cont(0),
                )
            }
        }

        private fun crc8(data: ByteArray): Byte {
            var crc = 0
            for (byte in data) {
                crc = crc xor (byte.toInt() and 0xFF)
                repeat(8) {
                    crc = if (crc and 0x80 != 0) ((crc shl 1) xor 0x07) and 0xFF
                    else (crc shl 1) and 0xFF
                }
            }
            return crc.toByte()
        }

        private fun crc16(data: ByteArray): Int {
            var crc = 0
            for (byte in data) {
                crc = crc xor ((byte.toInt() and 0xFF) shl 8)
                repeat(8) {
                    crc = if (crc and 0x8000 != 0) ((crc shl 1) xor 0x8005) and 0xFFFF
                    else (crc shl 1) and 0xFFFF
                }
            }
            return crc
        }
    }

    /** MSB-first bit packing, zero-padded to a byte boundary at the end. */
    private class BitWriter {
        private val out = java.io.ByteArrayOutputStream()
        private var current = 0
        private var filled = 0

        fun write(value: Int, bits: Int) {
            for (i in bits - 1 downTo 0) {
                current = (current shl 1) or ((value shr i) and 1)
                filled++
                if (filled == 8) {
                    out.write(current)
                    current = 0
                    filled = 0
                }
            }
        }

        fun write(value: Long, bits: Int) {
            for (i in bits - 1 downTo 0) {
                current = (current shl 1) or ((value shr i) and 1L).toInt()
                filled++
                if (filled == 8) {
                    out.write(current)
                    current = 0
                    filled = 0
                }
            }
        }

        fun toByteArray(): ByteArray {
            if (filled > 0) {
                out.write(current shl (8 - filled))
                current = 0
                filled = 0
            }
            return out.toByteArray()
        }
    }
}

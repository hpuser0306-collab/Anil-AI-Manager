package com.anil.aimanager

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Decodes up to two minutes of audio and returns normalized peak-amplitude bins. */
object AudioWaveformAnalyzer {
    fun analyze(
        context: Context,
        uri: Uri,
        binCount: Int = 120,
        maxDurationMs: Long = 120_000L
    ): FloatArray {
        if (binCount <= 0 || maxDurationMs <= 0) return FloatArray(0)
        var extractor: MediaExtractor? = null
        var decoder: MediaCodec? = null
        try {
            extractor = MediaExtractor()
            extractor.setDataSource(context, uri, null)
            val audioTrack = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: return FloatArray(0)
            val format = extractor.getTrackFormat(audioTrack)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return FloatArray(0)
            extractor.selectTrack(audioTrack)

            val declaredDurationUs = if (format.containsKey(MediaFormat.KEY_DURATION))
                format.getLong(MediaFormat.KEY_DURATION) else maxDurationMs * 1000L
            val durationUs = min(
                declaredDurationUs.takeIf { it > 0L } ?: maxDurationMs * 1000L,
                maxDurationMs * 1000L
            )
            var sampleRate = format.integerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 44_100)
            var channelCount = format.integerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 1)
            val peaks = FloatArray(binCount)

            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(format, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var idleLoops = 0
            while (!outputDone && idleLoops < 5_000) {
                var worked = false
                if (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(10_000L)
                    if (inputIndex >= 0) {
                        val inputBuffer = decoder.getInputBuffer(inputIndex)
                            ?: throw IllegalStateException("Decoder input buffer unavailable")
                        inputBuffer.clear()
                        val sampleTimeUs = extractor.sampleTime
                        val size = if (sampleTimeUs < 0L || sampleTimeUs >= durationUs) {
                            -1
                        } else {
                            extractor.readSampleData(inputBuffer, 0)
                        }
                        if (size < 0) {
                            decoder.queueInputBuffer(
                                inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(
                                inputIndex, 0, size, sampleTimeUs, extractor.sampleFlags
                            )
                            extractor.advance()
                        }
                        worked = true
                    }
                }

                val outputIndex = decoder.dequeueOutputBuffer(info, 10_000L)
                when {
                    outputIndex >= 0 -> {
                        if (info.size > 0) {
                            val output = decoder.getOutputBuffer(outputIndex)
                            if (output != null) {
                                val outputFormat = decoder.outputFormat
                                sampleRate = outputFormat.integerOrDefault(MediaFormat.KEY_SAMPLE_RATE, sampleRate)
                                channelCount = outputFormat.integerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, channelCount)
                                collectPeaks(
                                    output, info, sampleRate, channelCount, durationUs, peaks,
                                    outputFormat.integerOrDefault(MediaFormat.KEY_PCM_ENCODING, 2)
                                )
                            }
                        }
                        outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        decoder.releaseOutputBuffer(outputIndex, false)
                        worked = true
                    }
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outputFormat = decoder.outputFormat
                        sampleRate = outputFormat.integerOrDefault(MediaFormat.KEY_SAMPLE_RATE, sampleRate)
                        channelCount = outputFormat.integerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, channelCount)
                        worked = true
                    }
                    outputIndex == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> worked = true
                }
                idleLoops = if (worked) 0 else idleLoops + 1
            }
            val maximum = peaks.maxOrNull() ?: 0f
            if (maximum <= 0f) return FloatArray(0)
            return FloatArray(peaks.size) { index -> (peaks[index] / maximum).coerceIn(0f, 1f) }
        } catch (_: Exception) {
            return FloatArray(0)
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor?.release() }
        }
    }

    private fun collectPeaks(
        source: java.nio.ByteBuffer,
        info: MediaCodec.BufferInfo,
        sampleRate: Int,
        channelCount: Int,
        durationUs: Long,
        peaks: FloatArray,
        pcmEncoding: Int
    ) {
        if (sampleRate <= 0 || channelCount <= 0 || durationUs <= 0L) return
        val bytesPerSample = if (pcmEncoding == 4) 4 else 2
        val bytesPerFrame = bytesPerSample * channelCount
        if (bytesPerFrame <= 0) return
        val buffer = source.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        buffer.clear()
        val start = info.offset.coerceAtLeast(0)
        val end = (info.offset + info.size).coerceAtMost(buffer.capacity())
        if (end <= start) return
        buffer.position(start)
        buffer.limit(end)
        val frameCount = (end - start) / bytesPerFrame
        val step = 8
        var frame = 0
        while (frame < frameCount) {
            var peak = 0f
            repeat(channelCount) {
                val amplitude = if (pcmEncoding == 4 && buffer.remaining() >= 4) {
                    abs(buffer.float)
                } else if (buffer.remaining() >= 2) {
                    abs(buffer.short.toFloat() / 32768f)
                } else 0f
                peak = max(peak, amplitude)
            }
            val presentationUs = info.presentationTimeUs + frame.toLong() * 1_000_000L / sampleRate
            if (presentationUs >= durationUs) break
            val bin = ((presentationUs * peaks.size) / durationUs)
                .toInt().coerceIn(0, peaks.lastIndex)
            peaks[bin] = max(peaks[bin], peak.coerceIn(0f, 1f))
            val skippedFrames = min(step - 1, frameCount - frame - 1)
            val skipBytes = skippedFrames * bytesPerFrame
            buffer.position((buffer.position() + skipBytes).coerceAtMost(buffer.limit()))
            frame += step
        }
    }

    private fun MediaFormat.integerOrDefault(key: String, fallback: Int): Int =
        if (containsKey(key)) getInteger(key) else fallback
}

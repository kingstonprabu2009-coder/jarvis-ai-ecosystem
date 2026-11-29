package com.kingston.jarvis.voice

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicLong

class MicrophoneCapture {
    private val executor = Executors.newSingleThreadExecutor()
    private val generation = AtomicLong(0)
    @Volatile private var activeRecorder: AudioRecord? = null

    fun captureWav(durationMs: Int = 4500, callback: (Result<ByteArray>) -> Unit) {
        val requestId = generation.incrementAndGet()
        executor.execute {
            try {
                if (requestId != generation.get()) throw CancellationException("Microphone capture stopped")
                val sampleRate = 16000
                val channel = AudioFormat.CHANNEL_IN_MONO
                val encoding = AudioFormat.ENCODING_PCM_16BIT
                val min = AudioRecord.getMinBufferSize(sampleRate, channel, encoding)
                check(min > 0) { "AudioRecord unsupported: getMinBufferSize=$min" }
                val recorder = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, channel, encoding, maxOf(min, sampleRate * 2))
                activeRecorder = recorder
                check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone capture unavailable: AudioRecord initialization failed" }
                val pcm = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                try {
                    recorder.startRecording()
                    check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone capture did not enter RECORDING state" }
                    val deadline = System.currentTimeMillis() + durationMs
                    while (System.currentTimeMillis() < deadline && requestId == generation.get()) {
                        val count = recorder.read(buffer, 0, buffer.size)
                        if (requestId != generation.get()) throw CancellationException("Microphone capture stopped")
                        if (count < 0) error("Microphone read failed: AudioRecord error $count")
                        if (count > 0) pcm.write(buffer, 0, count)
                    }
                } finally {
                    try { recorder.stop() } catch (_: Exception) {}
                    recorder.release()
                    if (activeRecorder === recorder) activeRecorder = null
                }
                if (requestId != generation.get()) throw CancellationException("Microphone capture stopped")
                val data = pcm.toByteArray()
                check(data.size > 1024) { "Microphone captured too little audio (${data.size} bytes)" }
                if (requestId == generation.get()) callback(Result.success(wav(data, sampleRate)))
            } catch (e: Exception) {
                if (requestId == generation.get()) callback(Result.failure(e))
            }
        }
    }

    fun cancel() {
        generation.incrementAndGet()
        try { activeRecorder?.stop() } catch (_: Exception) {}
    }

    fun shutdown() { cancel(); executor.shutdownNow() }

    private fun wav(pcm: ByteArray, sampleRate: Int): ByteArray {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII)); header.putInt(36 + pcm.size)
        header.put("WAVE".toByteArray(Charsets.US_ASCII)); header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16); header.putShort(1); header.putShort(1); header.putInt(sampleRate)
        header.putInt(sampleRate * 2); header.putShort(2); header.putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII)); header.putInt(pcm.size)
        return header.array() + pcm
    }
}

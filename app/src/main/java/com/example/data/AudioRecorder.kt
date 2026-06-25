package com.example.data

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class AudioRecorder {
    private val sampleRate = 16000
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT
    private val bufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)

    private var audioRecord: AudioRecord? = null
    private var isRecording = false
    private var recordingJob: Job? = null
    private val coroutineScope = CoroutineScope(Dispatchers.IO)

    private val _amplitudeFlow = MutableStateFlow(0f)
    val amplitudeFlow = _amplitudeFlow.asStateFlow()

    @SuppressLint("MissingPermission")
    fun startRecording(outputFile: File) {
        if (isRecording) return

        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                channelConfig,
                audioFormat,
                bufferSize.coerceAtLeast(1024)
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                audioRecord = null
                return
            }

            audioRecord?.startRecording()
            isRecording = true

            recordingJob = coroutineScope.launch {
                val buffer = ShortArray(bufferSize)
                val bos = ByteArrayOutputStream()

                try {
                    while (isRecording) {
                        val read = audioRecord?.read(buffer, 0, buffer.size) ?: 0
                        if (read > 0) {
                            var maxAmp = 0f
                            for (i in 0 until read) {
                                val value = kotlin.math.abs(buffer[i].toInt())
                                if (value > maxAmp) maxAmp = value.toFloat()

                                // Convert short to 2-byte PCM little endian
                                val shortVal = buffer[i]
                                bos.write(shortVal.toInt() and 0xFF)
                                bos.write((shortVal.toInt() shr 8) and 0xFF)
                            }
                            // Normalize amplitude to 0..1 for visualizers
                            _amplitudeFlow.value = (maxAmp / 32768f).coerceIn(0f, 1f)
                        }
                    }

                    // Save recorded PCM bytes to file
                    FileOutputStream(outputFile).use { fos ->
                        bos.writeTo(fos)
                    }
                } catch (e: IOException) {
                    e.printStackTrace()
                } finally {
                    try {
                        bos.close()
                    } catch (e: Exception) {
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            isRecording = false
        }
    }

    fun stopRecording(): File? {
        if (!isRecording) return null
        isRecording = false
        recordingJob?.cancel()
        recordingJob = null

        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        audioRecord = null
        _amplitudeFlow.value = 0f

        return null
    }

    val isCurrentlyRecording: Boolean
        get() = isRecording
}

package com.example.data

import android.content.Context
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class GeminiTtsService(private val context: Context) {
    private val tag = "GeminiTtsService"
    private var nativeTts: TextToSpeech? = null
    private var isNativeTtsReady = false
    private var mediaPlayer: MediaPlayer? = null

    init {
        // Initialize Native TextToSpeech as a reliable offline fallback
        nativeTts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val locale = Locale("ar") // Arabic
                val result = nativeTts?.setLanguage(locale)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.e(tag, "Arabic language is not supported or missing data in native TTS.")
                    nativeTts?.language = Locale.US // Fallback to English
                }
                isNativeTtsReady = true
            } else {
                Log.e(tag, "Native TTS initialization failed.")
            }
        }
    }

    /**
     * Converts the given Arabic text to speech.
     * Tries the premium Gemini model "gemini-3.1-flash-tts-preview" first.
     * Falls back to offline native Android TextToSpeech if the API call fails or key is missing.
     */
    suspend fun speak(text: String, onCompletion: () -> Unit = {}) {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            Log.w(tag, "Gemini API key is empty or placeholder. Falling back to native Android TTS.")
            speakWithNativeTts(text, onCompletion)
            return
        }

        val success = speakWithGemini(text, apiKey, onCompletion)
        if (!success) {
            Log.w(tag, "Gemini TTS failed. Falling back to native Android TTS.")
            speakWithNativeTts(text, onCompletion)
        }
    }

    private suspend fun speakWithGemini(text: String, apiKey: String, onCompletion: () -> Unit): Boolean = withContext(Dispatchers.IO) {
        try {
            stopPlayback()

            val urlStr = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-tts-preview:generateContent?key=$apiKey"
            val url = URL(urlStr)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true
            conn.connectTimeout = 15000
            conn.readTimeout = 15000

            // Request body according to example 9
            val requestJson = JSONObject().apply {
                val contentsArray = org.json.JSONArray().apply {
                    val contentObj = JSONObject().apply {
                        val partsArray = org.json.JSONArray().apply {
                            val partObj = JSONObject().apply {
                                // Direct instruction for Arabic speech
                                put("text", "اقرأ هذا الاسم بوضوح تام وبصوت دافئ ومحبب ومباشر بدون أي كلمات إضافية: $text")
                            }
                            put(partObj)
                        }
                        put("parts", partsArray)
                    }
                    put(contentObj)
                }
                put("contents", contentsArray)

                val generationConfig = JSONObject().apply {
                    val responseModalities = org.json.JSONArray().apply {
                        put("AUDIO")
                    }
                    put("responseModalities", responseModalities)

                    val speechConfig = JSONObject().apply {
                        val voiceConfig = JSONObject().apply {
                            val prebuiltVoiceConfig = JSONObject().apply {
                                put("voiceName", "Kore") // Friendly, clear prebuilt voice
                            }
                            put("prebuiltVoiceConfig", prebuiltVoiceConfig)
                        }
                        put("voiceConfig", voiceConfig)
                    }
                    put("speechConfig", speechConfig)
                }
                put("generationConfig", generationConfig)
            }

            conn.outputStream.use { os ->
                val input = requestJson.toString().toByteArray(Charsets.UTF_8)
                os.write(input, 0, input.size)
            }

            val responseCode = conn.responseCode
            if (responseCode == HttpURLConnection.HTTP_OK) {
                val responseText = conn.inputStream.bufferedReader().use { it.readText() }
                val responseObj = JSONObject(responseText)

                val candidates = responseObj.optJSONArray("candidates")
                if (candidates != null && candidates.length() > 0) {
                    val firstCandidate = candidates.getJSONObject(0)
                    val content = firstCandidate.optJSONObject("content")
                    val parts = content?.optJSONArray("parts")
                    if (parts != null && parts.length() > 0) {
                        for (p in 0 until parts.length()) {
                            val part = parts.getJSONObject(p)
                            val inlineData = part.optJSONObject("inlineData")
                            if (inlineData != null) {
                                val mimeType = inlineData.optString("mimeType", "")
                                val base64Data = inlineData.optString("data", "")
                                if (base64Data.isNotEmpty()) {
                                    val audioBytes = Base64.decode(base64Data, Base64.DEFAULT)
                                    playAudioBytes(audioBytes, onCompletion)
                                    return@withContext true
                                }
                            }
                        }
                    }
                }
            } else {
                val errorStream = conn.errorStream?.bufferedReader()?.use { it.readText() }
                Log.e(tag, "Gemini API Error Code: $responseCode, response: $errorStream")
            }
        } catch (e: Exception) {
            Log.e(tag, "Exception during Gemini TTS api call", e)
        }
        return@withContext false
    }

    private suspend fun playAudioBytes(audioBytes: ByteArray, onCompletion: () -> Unit) = withContext(Dispatchers.Main) {
        try {
            val tempFile = File.createTempFile("gemini_tts_", ".wav", context.cacheDir)
            tempFile.deleteOnExit()

            FileOutputStream(tempFile).use { fos ->
                BufferedOutputStream(fos).use { bos ->
                    bos.write(audioBytes)
                }
            }

            mediaPlayer = MediaPlayer().apply {
                setDataSource(tempFile.absolutePath)
                prepare()
                setOnCompletionListener {
                    it.release()
                    mediaPlayer = null
                    tempFile.delete()
                    onCompletion()
                }
                start()
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to play audio bytes", e)
            onCompletion()
        }
    }

    private fun speakWithNativeTts(text: String, onCompletion: () -> Unit) {
        if (!isNativeTtsReady || nativeTts == null) {
            Log.e(tag, "Native TTS is not ready yet.")
            onCompletion()
            return
        }

        nativeTts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                onCompletion()
            }
            override fun onError(utteranceId: String?) {
                onCompletion()
            }
        })

        val params = android.os.Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "MessageId")
        }
        nativeTts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "MessageId")
    }

    fun stopPlayback() {
        try {
            mediaPlayer?.let {
                if (it.isPlaying) {
                    it.stop()
                }
                it.release()
            }
            mediaPlayer = null
        } catch (e: Exception) {
        }
        try {
            nativeTts?.stop()
        } catch (e: Exception) {
        }
    }

    fun shutdown() {
        stopPlayback()
        nativeTts?.shutdown()
    }
}

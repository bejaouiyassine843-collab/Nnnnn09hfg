package com.example.ui

import android.app.Application
import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.AudioAnalyzer
import com.example.data.AudioRecorder
import com.example.data.Contact
import com.example.data.GeminiTtsService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID

sealed class AppScreen {
    object Main : AppScreen()
    data class Calling(val contact: Contact) : AppScreen()
    object Settings : AppScreen()
    data class AddEditContact(val contact: Contact? = null) : AppScreen()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val database = AppDatabase.getDatabase(context)
    private val contactDao = database.contactDao()

    private val sharedPrefs = context.getSharedPreferences("elder_voice_prefs", Context.MODE_PRIVATE)
    private val recorder = AudioRecorder()
    private val ttsService = GeminiTtsService(context)

    // UI state flows
    private val _currentScreen = MutableStateFlow<AppScreen>(AppScreen.Main)
    val currentScreen = _currentScreen.asStateFlow()

    // Observe contacts list
    val contacts = contactDao.getAllContacts().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    // Sensitivity threshold slider (1 to 10)
    private val _sensitivity = MutableStateFlow(sharedPrefs.getInt("global_sensitivity", 5))
    val sensitivity = _sensitivity.asStateFlow()

    // Recording states
    private val _isVoiceSearching = MutableStateFlow(false)
    val isVoiceSearching = _isVoiceSearching.asStateFlow()

    private val _isRecordingReference = MutableStateFlow(false)
    val isRecordingReference = _isRecordingReference.asStateFlow()

    // Current voice recording amplitude for UI animations
    val amplitude = recorder.amplitudeFlow

    // Matching notification flows
    private val _matchStatusMessage = MutableSharedFlow<String>()
    val matchStatusMessage: SharedFlow<String> = _matchStatusMessage.asSharedFlow()

    private val _matchSuccessFlash = MutableSharedFlow<Boolean>()
    val matchSuccessFlash: SharedFlow<Boolean> = _matchSuccessFlash.asSharedFlow()

    private val _matchFailedPulse = MutableSharedFlow<Boolean>()
    val matchFailedPulse: SharedFlow<Boolean> = _matchFailedPulse.asSharedFlow()

    // Temporary files
    private val voiceSearchFile = File(context.cacheDir, "voice_search_temp.pcm")
    private var tempReferenceFile: File? = null

    // For playing the recorded reference sound in add/edit screen
    private var localMediaPlayer: MediaPlayer? = null
    private var simulatedRingtonePlayer: MediaPlayer? = null

    init {
        // Pre-create search file path
        if (voiceSearchFile.exists()) voiceSearchFile.delete()
    }

    fun setSensitivity(value: Int) {
        _sensitivity.value = value
        sharedPrefs.edit().putInt("global_sensitivity", value).apply()
    }

    fun navigateTo(screen: AppScreen) {
        stopAnyMediaPlayers()
        ttsService.stopPlayback()
        _currentScreen.value = screen
    }

    // --- VOICE SEARCH (MAIN SCREEN) ---

    fun toggleVoiceSearch() {
        viewModelScope.launch {
            if (_isVoiceSearching.value) {
                // Stop recording and start matching
                recorder.stopRecording()
                _isVoiceSearching.value = false
                performVoiceMatch()
            } else {
                // Start recording
                _isVoiceSearching.value = true
                if (voiceSearchFile.exists()) voiceSearchFile.delete()
                recorder.startRecording(voiceSearchFile)
            }
        }
    }

    private suspend fun performVoiceMatch() = withContext(Dispatchers.IO) {
        if (!voiceSearchFile.exists() || voiceSearchFile.length() == 0L) {
            _matchStatusMessage.emit("لا يوجد صوت مسجل")
            return@withContext
        }

        val searchBytes = voiceSearchFile.readBytes()
        if (searchBytes.size < 1000) {
            // Audio sample too short
            speakText("لم أتعرف على الاسم، يرجى المحاولة مرة أخرى") {
                viewModelScope.launch { _matchFailedPulse.emit(true) }
            }
            return@withContext
        }

        val searchMFCC = AudioAnalyzer.extractMFCC(searchBytes)
        val allContacts = contacts.value
        if (allContacts.isEmpty()) {
            speakText("لا توجد جهات اتصال مسجلة بعد")
            return@withContext
        }

        var bestContact: Contact? = null
        var lowestDistance = Double.MAX_VALUE

        // Scan all contacts for the best match
        for (contact in allContacts) {
            val audioPath = contact.audioPath ?: continue
            val refFile = File(audioPath)
            if (refFile.exists()) {
                val refBytes = refFile.readBytes()
                val refMFCC = AudioAnalyzer.extractMFCC(refBytes)
                val distance = AudioAnalyzer.computeDTWDistance(searchMFCC, refMFCC)
                Log.d("VoiceMatch", "Contact: ${contact.name}, DTW Distance: $distance")

                if (distance < lowestDistance) {
                    lowestDistance = distance
                    bestContact = contact
                }
            }
        }

        // Calculate dynamic threshold based on slider
        // 1 (strict) maps to ~0.16f, 10 (relaxed) maps to ~0.35f
        val sliderVal = _sensitivity.value
        val threshold = 0.14f + (sliderVal / 10f) * 0.21f

        Log.d("VoiceMatch", "Best Match: ${bestContact?.name}, Distance: $lowestDistance, Threshold: $threshold")

        if (bestContact != null && lowestDistance < threshold) {
            // MATCH SUCCESS!
            withContext(Dispatchers.Main) {
                _matchSuccessFlash.emit(true)
                startSimulatedCall(bestContact)
            }
        } else {
            // MATCH FAIL!
            speakText("عذراً، لم أتعرف على الاسم، يرجى إعادة المحاولة") {
                viewModelScope.launch { _matchFailedPulse.emit(true) }
            }
        }
    }

    // --- DIRECT DIALING ---

    fun startDirectCall(contact: Contact) {
        viewModelScope.launch {
            _matchSuccessFlash.emit(true)
            startSimulatedCall(contact)
        }
    }

    private fun startSimulatedCall(contact: Contact) {
        navigateTo(AppScreen.Calling(contact))
        speakText("يتم الآن الاتصال بـ ${contact.name}") {
            // After TTS finishes speaking the name, start playing the simulated ringing sound
            playSimulatedRingtone()
        }
    }

    private fun playSimulatedRingtone() {
        try {
            stopAnyMediaPlayers()
            // Play standard calling ringtone from resource or custom sound
            // Let's create an empty media player to play standard ringtone if available or generate simple tone
            // Since we want 100% reliability on any emulator, let's play a built-in sound if possible,
            // or just trigger simulated animation.
            // Let's create a beautiful sound generator or use system dial tone
            val uri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)
            simulatedRingtonePlayer = MediaPlayer().apply {
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            // Fallback to simple dtmf/beeps or none if ringtone manager fails
            Log.e("MainViewModel", "Failed to play default system ringtone", e)
        }
    }

    fun endCall() {
        stopAnyMediaPlayers()
        ttsService.stopPlayback()
        navigateTo(AppScreen.Main)
    }

    // --- ADD / EDIT CONTACT MANAGEMENT ---

    fun startAddContact() {
        tempReferenceFile = File(context.filesDir, "temp_ref_${UUID.randomUUID()}.pcm")
        navigateTo(AppScreen.AddEditContact(null))
    }

    fun startEditContact(contact: Contact) {
        tempReferenceFile = File(context.filesDir, "temp_ref_${UUID.randomUUID()}.pcm")
        // If they already have a recorded sound, copy it to temp file so we can edit/preview it
        contact.audioPath?.let { path ->
            val srcFile = File(path)
            if (srcFile.exists()) {
                srcFile.copyTo(tempReferenceFile!!, overwrite = true)
            }
        }
        navigateTo(AppScreen.AddEditContact(contact))
    }

    fun toggleRecordingReference() {
        val file = tempReferenceFile ?: return
        viewModelScope.launch {
            if (_isRecordingReference.value) {
                recorder.stopRecording()
                _isRecordingReference.value = false
            } else {
                _isRecordingReference.value = true
                if (file.exists()) file.delete()
                recorder.startRecording(file)
            }
        }
    }

    fun hasRecordedReference(): Boolean {
        val file = tempReferenceFile ?: return false
        return file.exists() && file.length() > 1000
    }

    fun playRecordedReference() {
        val file = tempReferenceFile ?: return
        if (!file.exists()) return

        try {
            stopAnyMediaPlayers()
            val pcmBytes = file.readBytes()
            // Convert PCM 16-bit Mono bytes to playable WAV file temporarily
            val wavFile = File(context.cacheDir, "temp_play.wav")
            writeWavHeader(wavFile, pcmBytes)

            localMediaPlayer = MediaPlayer().apply {
                setDataSource(wavFile.absolutePath)
                prepare()
                start()
                setOnCompletionListener {
                    it.release()
                    localMediaPlayer = null
                    wavFile.delete()
                }
            }
        } catch (e: Exception) {
            Log.e("MainViewModel", "Error playing PCM audio", e)
        }
    }

    private fun writeWavHeader(wavFile: File, pcmBytes: ByteArray) {
        val totalAudioLen = pcmBytes.size.toLong()
        val totalDataLen = totalAudioLen + 36
        val longSampleRate = 16000L
        val channels = 1
        val byteRate = longSampleRate * channels * 16 / 8

        val header = ByteArray(44)
        header[0] = 'R'.code.toByte() // RIFF
        header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte()
        header[3] = 'F'.code.toByte()
        header[4] = (totalDataLen and 0xff).toByte()
        header[5] = ((totalDataLen shr 8) and 0xff).toByte()
        header[6] = ((totalDataLen shr 16) and 0xff).toByte()
        header[7] = ((totalDataLen shr 24) and 0xff).toByte()
        header[8] = 'W'.code.toByte() // WAVE
        header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte()
        header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte() // 'fmt ' chunk
        header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte()
        header[15] = ' '.code.toByte()
        header[16] = 16 // 16 for PCM
        header[17] = 0
        header[18] = 0
        header[19] = 0
        header[20] = 1 // PCM = 1
        header[21] = 0
        header[22] = channels.toByte()
        header[23] = 0
        header[24] = (longSampleRate and 0xff).toByte()
        header[25] = ((longSampleRate shr 8) and 0xff).toByte()
        header[26] = ((longSampleRate shr 16) and 0xff).toByte()
        header[27] = ((longSampleRate shr 24) and 0xff).toByte()
        header[28] = (byteRate and 0xff).toByte()
        header[29] = ((byteRate shr 8) and 0xff).toByte()
        header[30] = ((byteRate shr 16) and 0xff).toByte()
        header[31] = ((byteRate shr 24) and 0xff).toByte()
        header[32] = (channels * 16 / 8).toByte() // block align
        header[33] = 0
        header[34] = 16 // bits per sample
        header[35] = 0
        header[36] = 'd'.code.toByte() // data chunk
        header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte()
        header[39] = 'a'.code.toByte()
        header[40] = (totalAudioLen and 0xff).toByte()
        header[41] = ((totalAudioLen shr 8) and 0xff).toByte()
        header[42] = ((totalAudioLen shr 16) and 0xff).toByte()
        header[43] = ((totalAudioLen shr 24) and 0xff).toByte()

        FileOutputStream(wavFile).use { fos ->
            fos.write(header)
            fos.write(pcmBytes)
        }
    }

    fun saveContact(
        existingContact: Contact?,
        name: String,
        phoneNumber: String,
        imageUriStr: String?
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            // Save the audio reference permanently
            val permanentAudioFile = File(context.filesDir, "ref_${UUID.randomUUID()}.pcm")
            tempReferenceFile?.let { temp ->
                if (temp.exists()) {
                    temp.copyTo(permanentAudioFile, overwrite = true)
                }
            }

            // Copy image if it's selected from gallery/camera
            var savedImagePath: String? = existingContact?.imagePath
            if (imageUriStr != null && imageUriStr.startsWith("content://")) {
                try {
                    val imgFile = File(context.filesDir, "img_${UUID.randomUUID()}.jpg")
                    val isStream: InputStream? = context.contentResolver.openInputStream(Uri.parse(imageUriStr))
                    if (isStream != null) {
                        FileOutputStream(imgFile).use { fos ->
                            isStream.copyTo(fos)
                        }
                        savedImagePath = imgFile.absolutePath
                    }
                } catch (e: Exception) {
                    Log.e("MainViewModel", "Error saving image from content resolver", e)
                }
            } else if (imageUriStr != null) {
                // If it's a built-in avatar identifier, store it as is
                savedImagePath = imageUriStr
            }

            val audioPathToSave = if (permanentAudioFile.exists()) {
                // If we created a new recording, delete the old audio file to save space
                existingContact?.audioPath?.let { oldPath ->
                    val oldFile = File(oldPath)
                    if (oldFile.exists()) oldFile.delete()
                }
                permanentAudioFile.absolutePath
            } else {
                existingContact?.audioPath
            }

            if (existingContact == null) {
                // Insert new
                val newContact = Contact(
                    name = name,
                    phoneNumber = phoneNumber,
                    imagePath = savedImagePath,
                    audioPath = audioPathToSave
                )
                contactDao.insertContact(newContact)
            } else {
                // Update
                val updatedContact = existingContact.copy(
                    name = name,
                    phoneNumber = phoneNumber,
                    imagePath = savedImagePath,
                    audioPath = audioPathToSave
                )
                contactDao.updateContact(updatedContact)
            }

            // Cleanup temp file
            try {
                tempReferenceFile?.delete()
            } catch (e: Exception) {
            }

            withContext(Dispatchers.Main) {
                navigateTo(AppScreen.Settings)
            }
        }
    }

    fun deleteContact(contact: Contact) {
        viewModelScope.launch(Dispatchers.IO) {
            // Delete files
            contact.audioPath?.let { path ->
                val f = File(path)
                if (f.exists()) f.delete()
            }
            contact.imagePath?.let { path ->
                if (path.startsWith("/")) { // Local file
                    val f = File(path)
                    if (f.exists()) f.delete()
                }
            }
            contactDao.deleteContactById(contact.id)
        }
    }

    // --- HELPER UTILS ---

    private fun speakText(text: String, onCompletion: () -> Unit = {}) {
        viewModelScope.launch {
            ttsService.speak(text, onCompletion)
        }
    }

    private fun stopAnyMediaPlayers() {
        try {
            localMediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
            localMediaPlayer = null
        } catch (e: Exception) {
        }
        try {
            simulatedRingtonePlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
            simulatedRingtonePlayer = null
        } catch (e: Exception) {
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopAnyMediaPlayers()
        ttsService.shutdown()
    }
}

package com.nexora.quickai.service

import android.content.Intent
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * Registration endpoint required by VoiceInteractionService metadata.
 *
 * This placeholder does not perform speech-to-text. It reports a standard
 * recognition error until native speech recognition is implemented.
 */
class NexoraRecognitionService : RecognitionService() {

    override fun onStartListening(
        recognizerIntent: Intent,
        listener: Callback
    ) {
        listener.error(SpeechRecognizer.ERROR_CLIENT)
    }

    override fun onStopListening(listener: Callback) {
        // No recognition session is active.
    }

    override fun onCancel(listener: Callback) {
        // No recognition session is active.
    }
}
package com.nexora.quickai

import android.app.Activity
import com.nexora.quickai.service.NexoraOverlayService
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent

class NexoraVoiceInputActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            try {
                startActivityForResult(
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM),
                    1
                )
            } catch (e: Exception) {
                finish()
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode == RESULT_OK) {
            data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { text ->
                startForegroundService(
                    Intent(this, NexoraOverlayService::class.java)
                        .putExtra("voice_text", text)
                )
            }
        }
        finish()
    }
}
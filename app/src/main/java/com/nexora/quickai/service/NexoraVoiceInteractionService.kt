package com.nexora.quickai.service

import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.util.Log

private const val TAG = "NEXORA_ASSISTANT"

class NexoraVoiceInteractionService : VoiceInteractionService() {

    override fun onReady() {
        super.onReady()
        Log.i(TAG, "NEXORA voice interaction service is ready")
    }

    override fun onShutdown() {
        Log.i(TAG, "NEXORA voice interaction service shutting down")
        super.onShutdown()
    }
}

class NexoraVoiceInteractionSessionService :
    VoiceInteractionSessionService() {

    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        Log.i(TAG, "Creating NEXORA assistant session")
        return NexoraVoiceInteractionSession(this)
    }
}

class NexoraVoiceInteractionSession(
    private val sessionContext: android.content.Context
) : VoiceInteractionSession(sessionContext) {

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)

        Log.i(TAG, "NEXORA assistant invoked. Flags: $showFlags")

        try {
            val launchIntent = Intent(
                sessionContext,
                com.nexora.quickai.MainActivity::class.java
            )

            // Android launches this as an assistant activity.
            startAssistantActivity(launchIntent)

            Log.i(TAG, "Assistant activity launch requested")

            // Hide the assistant session after handing off activation.
            hide()

        } catch (e: Exception) {
            Log.e(TAG, "Assistant launch failed", e)
        }
    }
}
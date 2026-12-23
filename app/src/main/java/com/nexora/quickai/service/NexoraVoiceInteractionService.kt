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

    // Session and overlay callbacks run on the main thread in the same process.
    companion object {
        private var active: NexoraVoiceInteractionSession? = null

        fun finishActive() {
            active?.finish()
        }
    }

    override fun onPrepareShow(args: Bundle?, showFlags: Int) {
        super.onPrepareShow(args, showFlags)
        // The overlay owns the UI. Do not create a second assistant window.
        setUiEnabled(false)
    }

    override fun onDestroy() {
        if (active === this) active = null
        super.onDestroy()
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        active = this

        Log.i(TAG, "NEXORA assistant invoked. Flags: $showFlags")

        try {
            val launchIntent = Intent(
                sessionContext,
                com.nexora.quickai.MainActivity::class.java
            )

            // Android launches this as an assistant activity.
            startAssistantActivity(launchIntent)

            Log.i(TAG, "Assistant activity launch requested")

        } catch (e: Exception) {
            Log.e(TAG, "Assistant launch failed", e)
            finish()
        }
    }
}
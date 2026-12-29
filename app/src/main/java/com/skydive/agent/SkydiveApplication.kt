package com.skydive.agent

import android.app.Application
import com.skydive.agent.agent.AgentOrchestrator
import com.skydive.agent.data.KeystoreSecretStore
import com.skydive.agent.data.SettingsRepository
import com.skydive.agent.voice.VoiceController

class SkydiveApplication : Application() {
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var voiceController: VoiceController
        private set
    lateinit var orchestrator: AgentOrchestrator
        private set

    override fun onCreate() {
        super.onCreate()
        val secretStore = KeystoreSecretStore(this)
        settingsRepository = SettingsRepository(this, secretStore)
        voiceController = VoiceController(this)
        orchestrator = AgentOrchestrator(this, settingsRepository, voiceController)
    }
}

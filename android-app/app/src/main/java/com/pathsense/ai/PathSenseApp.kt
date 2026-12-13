package com.pathsense.ai

import android.app.Application
import com.pathsense.ai.accessibility.HapticAlertManager
import com.pathsense.ai.accessibility.HazardTtsEngine
import com.pathsense.ai.ai.AlertPrioritizer
import com.pathsense.ai.ai.OnnxHazardDetector
import com.pathsense.ai.ai.OnnxModelManager
import com.pathsense.ai.data.local.SessionPreferences
import com.pathsense.ai.data.remote.RetrofitClientFactory
import com.pathsense.ai.data.repository.AuthRepository
import com.pathsense.ai.data.repository.HazardRepository
import com.pathsense.ai.location.AndroidGpsProvider

class AppContainer(app: Application) {
    val preferences = SessionPreferences(app)
    val clientFactory = RetrofitClientFactory(preferences)
    val authRepository = AuthRepository(preferences, clientFactory)
    val hazardRepository = HazardRepository(preferences, clientFactory)
    val gpsProvider = AndroidGpsProvider(app)
    val modelManager = OnnxModelManager(app, preferences)
    val hazardDetector = OnnxHazardDetector(app, modelManager)
    val alertPrioritizer = AlertPrioritizer()
    val ttsEngine = HazardTtsEngine(app)
    val hapticManager = HapticAlertManager(app)
}

class PathSenseApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.hazardDetector.loadModel(useNnapi = container.preferences.config.value.useNnapi)
    }
}

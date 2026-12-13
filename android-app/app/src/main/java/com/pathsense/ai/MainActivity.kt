package com.pathsense.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pathsense.ai.ui.MainViewModel
import com.pathsense.ai.ui.navigation.PathSenseNavGraph
import com.pathsense.ai.ui.theme.PathSenseTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val config by viewModel.config.collectAsStateWithLifecycle()

            PathSenseTheme(
                ultraHighContrast = config.ultraHighContrast,
                largeTextBoost = config.largeTextBoost
            ) {
                PathSenseNavGraph(viewModel = viewModel)
            }
        }
    }
}

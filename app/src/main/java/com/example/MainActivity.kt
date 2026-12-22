package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.configureAppCheck
import com.example.ui.skydive.SkydiveAgentViewModel
import com.example.ui.theme.SkydiveAnyaTheme
import com.example.ui.voice.EnglishVoiceStudioScreen
import com.example.ui.voice.EnglishVoiceViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Optional Firebase App Check initialization before Compose/ViewModels (never blocks local mode).
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            SkydiveAnyaTheme {
                val voiceViewModel: EnglishVoiceViewModel = viewModel()
                val skydiveViewModel: SkydiveAgentViewModel = viewModel()
                LaunchedEffect(voiceViewModel, skydiveViewModel) {
                    skydiveViewModel.speakCallback = { text, emotion ->
                        voiceViewModel.speakAgentReply(text, emotion)
                    }
                }
                EnglishVoiceStudioScreen(
                    viewModel = voiceViewModel,
                    skydiveViewModel = skydiveViewModel,
                )
            }
        }
    }
}

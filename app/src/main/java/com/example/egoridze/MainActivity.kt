package com.example.egoridze

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.egoridze.ui.AgentScreen
import com.example.egoridze.ui.AgentViewModel
import com.example.egoridze.ui.theme.EgoridzeTheme

class MainActivity : ComponentActivity() {
    private val viewModel by viewModels<AgentViewModel> {
        AgentViewModel.factory(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            EgoridzeTheme {
                AgentScreen(viewModel = viewModel)
            }
        }
    }
}

package com.pumpset.manager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import com.pumpset.manager.ui.LocalContainer
import com.pumpset.manager.ui.PumpApp

class MainActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        (application as PumpSetApp).container.perf.refreshDevice()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PumpSetApp).container
        setContent {
            CompositionLocalProvider(LocalContainer provides container) {
                PumpApp()
            }
        }
    }
}

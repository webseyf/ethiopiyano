package com.ethiopiyano.research

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.ethiopiyano.research.data.local.ThemeMode
import com.ethiopiyano.research.ui.navigation.EthiopiyanoNavHost
import com.ethiopiyano.research.ui.theme.EthiopiyanoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as EthiopiyanoApp
        setContent {
            val themeMode by app.container.preferences.themeMode.collectAsState(initial = ThemeMode.SYSTEM)
            EthiopiyanoTheme(themeMode = themeMode) {
                EthiopiyanoNavHost(container = app.container)
            }
        }
    }
}


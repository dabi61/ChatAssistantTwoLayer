package com.example.screensemanticscanner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.screensemanticscanner.ui.ConsentScreen
import com.example.screensemanticscanner.ui.MainScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ScreenSemanticScannerTheme {
                AppRoot()
            }
        }
    }
}

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("screen_semantic_scanner", android.content.Context.MODE_PRIVATE)
    }
    var consentAccepted by remember {
        mutableStateOf(prefs.getBoolean("accessibility_disclosure_accepted", false))
    }

    if (consentAccepted) {
        MainScreen()
    } else {
        ConsentScreen(
            onAccept = {
                prefs.edit()
                    .putBoolean("accessibility_disclosure_accepted", true)
                    .apply()
                consentAccepted = true
            },
        )
    }
}

@Composable
private fun ScreenSemanticScannerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Color(0xFF145CA8),
            secondary = Color(0xFF386A20),
            tertiary = Color(0xFF7D5260),
            background = Color(0xFFF8FAFC),
            surface = Color.White,
            error = Color(0xFFBA1A1A),
        ),
        content = content,
    )
}

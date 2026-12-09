package com.znikang.idice

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.znikang.idice.ui.GameScreen

private val Scheme = lightColorScheme(
    primary = Color(0xFF3B6EF5),
    primaryContainer = Color(0xFFDCE6FF),
    surfaceVariant = Color(0xFFEFF2F7),
)

class MainActivity : ComponentActivity() {
    private lateinit var vm: GameController
    private var shake: ShakeDetector? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        vm = ViewModelProvider(this)[GameController::class.java]
        shake = ShakeDetector(this) { vm.shakeRoll() }
        val prefs = getSharedPreferences("idice", Context.MODE_PRIVATE)
        setContent {
            MaterialTheme(colorScheme = Scheme) {
                val controller: GameController = viewModel()
                var name by remember { mutableStateOf(prefs.getString("name", "") ?: "") }
                Surface(Modifier.fillMaxSize()) {
                    Scaffold { pad ->
                        Surface(Modifier.fillMaxSize().padding(pad)) {
                            GameScreen(controller, name) { name = it; prefs.edit().putString("name", it).apply() }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() { super.onResume(); shake?.start() }
    override fun onPause() { super.onPause(); shake?.stop() }
}

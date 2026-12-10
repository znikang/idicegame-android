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
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.znikang.idice.ui.CasinoBackground
import com.znikang.idice.ui.GameScreen
import com.znikang.idice.ui.Gold
import androidx.activity.SystemBarStyle

private val Cream = Color(0xFFF5EBDD)
private val Scheme = darkColorScheme(
    primary = Gold, onPrimary = Color(0xFF2A1A05),
    primaryContainer = Color(0x66E3B54A), onPrimaryContainer = Color(0xFFFFF4DC),
    secondary = Gold, onSecondary = Color(0xFF2A1A05),
    secondaryContainer = Color(0x66E3B54A), onSecondaryContainer = Color(0xFFFFF4DC),
    background = Color.Transparent, onBackground = Cream,
    surface = Color.Transparent, onSurface = Cream,
    surfaceVariant = Color(0x59000000), onSurfaceVariant = Color(0xFFCDB88E),
    surfaceContainerLowest = Color(0x33000000), surfaceContainerLow = Color(0x40000000),
    surfaceContainer = Color(0x59000000), surfaceContainerHigh = Color(0x59000000),
    surfaceContainerHighest = Color(0x59000000),
    outline = Color(0x99CDB88E), outlineVariant = Color(0x55CDB88E),
)

class MainActivity : ComponentActivity() {
    private lateinit var vm: GameController
    private var shake: ShakeDetector? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        vm = ViewModelProvider(this)[GameController::class.java]
        shake = ShakeDetector(this, onMotion = { vm.motion(it) }) { vm.shakeRoll() }
        val prefs = getSharedPreferences("idice", Context.MODE_PRIVATE)
        this.prefs = prefs
        if (savedInstanceState == null) handleLink(intent)
        setContent {
            MaterialTheme(colorScheme = Scheme) {
                val controller: GameController = viewModel()
                var name by remember { mutableStateOf(prefs.getString("name", "") ?: "") }
                CasinoBackground {
                    Scaffold(containerColor = Color.Transparent) { pad ->
                        Surface(Modifier.fillMaxSize().padding(pad), color = Color.Transparent) {
                            GameScreen(controller, name) { name = it; prefs.edit().putString("name", it).apply() }
                        }
                    }
                }
            }
        }
    }

    private var prefs: android.content.SharedPreferences? = null

    /** idice://join?… opened from the camera / another app: join that room. */
    private fun handleLink(i: android.content.Intent?) {
        val link = i?.data?.toString() ?: return
        val name = prefs?.getString("name", "").orEmpty().ifBlank { "玩家" }
        vm.joinFromText(link, name)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLink(intent)
    }

    override fun onResume() { super.onResume(); shake?.start() }
    override fun onPause() { super.onPause(); shake?.stop() }
}

package app.boltx

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.boltx.data.CoreSettingsStore
import app.boltx.data.coreSettingsDataStore
import android.app.Application
import app.boltx.data.AppState
import app.boltx.ui.BoltXApp
import app.boltx.ui.theme.BoltXTheme

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val state = AppState(
        app.getSharedPreferences("boltx", Context.MODE_PRIVATE),
        CoreSettingsStore(app.coreSettingsDataStore, viewModelScope),
    )
}

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            BoltXTheme { BoltXApp(vm.state) }
        }
    }
}

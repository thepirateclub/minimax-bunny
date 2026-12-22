package ru.thepirate.bunny

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ru.thepirate.bunny.data.RcDiagnostics
import ru.thepirate.bunny.ui.BunnyApp
import ru.thepirate.bunny.ui.theme.BunnyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent?.hasExtra(EXTRA_RC_DIAG) == true) {
            val variant = intent.getStringExtra(EXTRA_RC_DIAG).orEmpty()
            val appContext = applicationContext
            CoroutineScope(Dispatchers.IO).launch { RcDiagnostics.run(appContext, variant) }
        }
        enableEdgeToEdge()
        setContent {
            BunnyTheme {
                BunnyApp()
            }
        }
    }

    private companion object {
        const val EXTRA_RC_DIAG = "rc_diag"
    }
}

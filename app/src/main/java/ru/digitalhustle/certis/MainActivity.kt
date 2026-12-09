package ru.digitalhustle.certis

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ru.digitalhustle.certis.ui.CertisApp
import ru.digitalhustle.certis.ui.theme.CertisTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            CertisTheme {
                CertisApp()
            }
        }
    }
}

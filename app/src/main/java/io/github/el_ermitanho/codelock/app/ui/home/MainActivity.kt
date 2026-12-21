package io.github.el_ermitanho.codelock.app.ui.home

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import io.github.el_ermitanho.arcanos.ui.ArcanosTema
import io.github.el_ermitanho.arcanos.ui.arcanosFamiliasGoogle
import io.github.el_ermitanho.codelock.app.R

private val familias by lazy { arcanosFamiliasGoogle(R.array.arcanos_fuentes_certs) }

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ArcanosTema(familias = familias) {
                HomeScreen()
            }
        }
    }
}

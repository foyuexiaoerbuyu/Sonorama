package com.sonorama.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.sonorama.app.ui.SonoramaApp
import com.sonorama.app.ui.theme.C
import com.sonorama.app.ui.theme.SonoramaTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.parseColor("#07070A")
        window.navigationBarColor = Color.parseColor("#07070A")

        setContent {
            SonoramaTheme {
                Surface(Modifier.fillMaxSize().background(C.Bg), color = C.Bg) {
                    SonoramaApp()
                }
            }
        }
    }
}
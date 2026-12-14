package com.jalam.asmllm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.jalam.asmllm.ui.AsmApp
import com.jalam.asmllm.ui.AsmTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            AsmTheme {
                AsmApp()
            }
        }
    }
}

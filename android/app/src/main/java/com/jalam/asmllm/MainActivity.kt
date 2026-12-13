package com.jalam.asmllm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.jalam.asmllm.ui.AsmApp
import com.jalam.asmllm.ui.AsmTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AsmTheme {
                AsmApp()
            }
        }
    }
}

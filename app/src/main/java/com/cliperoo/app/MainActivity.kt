package com.cliperoo.app
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import androidx.compose.material3.MaterialTheme
import com.cliperoo.app.core.*
import com.cliperoo.app.ui.CliperooApp
class MainActivity : ComponentActivity() {
    private lateinit var controller: AppController
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val graph=AppGraph(applicationContext)
        controller=AppController(graph.store,graph.wellbeing,graph.social, lifecycleScope)
        setContent { MaterialTheme { CliperooApp(controller) } }
    }
    override fun onResume() { super.onResume(); if(::controller.isInitialized) controller.refresh() }
}

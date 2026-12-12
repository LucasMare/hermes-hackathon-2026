package com.cliperoo.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.app.Application
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.AppGraph
import com.cliperoo.app.core.Mode
import com.cliperoo.app.data.FirebaseSocialGateway
import com.cliperoo.app.ui.CliperooApp
import com.cliperoo.app.wellbeing.AndroidWellbeingGateway

// Preserve unsaved edits and an active invitation across rotation and scanner launches.
class CliperooModel(app: Application) : AndroidViewModel(app) {
    private val usage = Mode.valueOf(BuildConfig.USAGE_MODE)
    private val social = Mode.valueOf(BuildConfig.SOCIAL_MODE)
    private val graph = AppGraph(
        context = app,
        usageMode = usage,
        socialMode = social,
        liveUsage = if (usage == Mode.LIVE) AndroidWellbeingGateway(app) else null,
        liveSocial = if (social == Mode.LIVE) FirebaseSocialGateway.create(app) else null
    )
    val controller = AppController(graph.store, graph.wellbeing, graph.social, viewModelScope)
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<CliperooModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CliperooApp(model.controller) }
    }

    override fun onResume() {
        super.onResume()
        model.controller.refresh()
    }
}

package com.cliperoo.app

import android.os.Bundle
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import com.cliperoo.app.wellbeing.AlertOptions
import com.cliperoo.app.wellbeing.ClipperWorker
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import android.app.Application
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.AppGraph
import com.cliperoo.app.core.Mode
import com.cliperoo.app.data.FirebaseSocialGateway
import com.cliperoo.app.ui.AppStartup
import com.cliperoo.app.ui.BrandedStartup
import com.cliperoo.app.ui.CliperooApp
import com.cliperoo.app.ui.startupLaunch
import com.cliperoo.app.ui.components.ClipperAppearance
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.cliperoo.app.wellbeing.AndroidWellbeingGateway

// Preserve unsaved edits and an active invitation across rotation and scanner launches.
class CliperooModel(private val app: Application) : AndroidViewModel(app) {
    private val startupState = MutableStateFlow<AppStartup>(AppStartup.Loading)
    internal val startup = startupState.asStateFlow()
    private var initialization: Job? = null

    init { initialize() }

    fun initialize() {
        if (initialization?.isActive == true || startupState.value is AppStartup.Ready) return
        startupState.value = AppStartup.Loading
        initialization = viewModelScope.launch {
            startupState.value = try {
                AppStartup.Ready(withContext(Dispatchers.IO) {
                    val usage = Mode.valueOf(BuildConfig.USAGE_MODE)
                    val social = Mode.valueOf(BuildConfig.SOCIAL_MODE)
                    val graph = AppGraph(
                        context = app,
                        usageMode = usage,
                        socialMode = social,
                        liveUsage = if (usage == Mode.LIVE) AndroidWellbeingGateway(app) else null,
                        liveSocial = if (social == Mode.LIVE) FirebaseSocialGateway.create(app) else null
                    )
                    AppController(graph.store, graph.wellbeing, graph.social, viewModelScope) {
                        ClipperAppearance.read(app)
                    }
                })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                android.util.Log.e("CliperooStartup", "Application initialization failed", failure)
                AppStartup.Failed
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<CliperooModel>()

    private val openHome = mutableIntStateOf(0)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == "com.cliperoo.app.HOME") openHome.intValue++
    }

    override fun onStart() {
        super.onStart()
        ClipperWorker.visible = true
    }

    override fun onStop() {
        ClipperWorker.visible = false
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val launch = startupLaunch()
        super.onCreate(savedInstanceState)
        AlertOptions.read(this).schedule(this)
        val startup = model.startup
        setContent {
            val state by startup.collectAsStateWithLifecycle()
            BrandedStartup(state, launch, model::initialize) { controller ->
                CliperooApp(controller, openHome.intValue)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                val controller = startup.filterIsInstance<AppStartup.Ready>().first().controller
                val settings = getSharedPreferences("cliperoo_ui", MODE_PRIVATE)
                if (settings.getBoolean("privacy_explained_v2", false) && settings.getBoolean("habits_enabled", true)) {
                    controller.refresh()
                }
            }
        }
    }
}

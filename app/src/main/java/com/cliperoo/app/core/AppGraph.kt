package com.cliperoo.app.core

import android.content.Context
import com.cliperoo.app.data.DemoSocial
import com.cliperoo.app.data.LocalJsonStore
import com.cliperoo.app.wellbeing.DemoWellbeing

/** Select each mode explicitly. Missing live adapters are wiring errors. */
class AppGraph(
    context: Context,
    usageMode: Mode = Mode.DEMO,
    socialMode: Mode = Mode.DEMO,
    liveUsage: WellbeingGateway? = null,
    liveSocial: ConsentGateway? = null
) {
    val store: LocalStore = LocalJsonStore(context)
    val wellbeing: WellbeingGateway = when (usageMode) {
        Mode.DEMO -> DemoWellbeing()
        Mode.LIVE -> requireNotNull(liveUsage).also { require(it.mode == Mode.LIVE) }
    }
    val social: SocialGateway = when (socialMode) {
        Mode.DEMO -> DemoSocial()
        Mode.LIVE -> requireNotNull(liveSocial).also { require(it.mode == Mode.LIVE) }
    }
}

package com.cliperoo.app.core
import android.content.Context
import com.cliperoo.app.data.*
import com.cliperoo.app.wellbeing.*
/** Integration lead owns this wiring. Replace each gateway independently. */
class AppGraph(context: Context) {
    val store: LocalStore = LocalJsonStore(context)
    val wellbeing: WellbeingGateway = DemoWellbeing()
    val social: SocialGateway = DemoSocial()
}

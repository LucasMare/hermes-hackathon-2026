package com.cliperoo.app.wellbeing
import com.cliperoo.app.core.*
class DemoWellbeing : WellbeingGateway {
    override val mode = Mode.DEMO
    override fun read(selectedApps: Set<String>, previous: WellbeingState) = previous
    override fun simulate(previous: WellbeingState, delta: Int) = previous.copy(strain = (previous.strain + delta).coerceIn(0,100))
}

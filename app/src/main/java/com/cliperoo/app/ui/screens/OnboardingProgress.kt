package com.cliperoo.app.ui.screens

import androidx.compose.runtime.saveable.listSaver

internal enum class WelcomeStep { MEET, USAGE, OVERLAY, NOTIFICATIONS, APPS, READY }

internal data class WelcomePermissions(
    val usage: Boolean,
    val overlay: Boolean,
    val notifications: Boolean,
) {
    fun grants(step: WelcomeStep) = when (step) {
        WelcomeStep.USAGE -> usage
        WelcomeStep.OVERLAY -> overlay
        WelcomeStep.NOTIFICATIONS -> notifications
        else -> false
    }
}

internal data class WelcomeActivation(val monitor: Boolean, val living: Boolean, val reminders: Boolean)

internal data class OnboardingProgress(
    val step: WelcomeStep = WelcomeStep.MEET,
    val attempted: Boolean = false,
    val skipped: Set<WelcomeStep> = emptySet(),
) {
    fun advance(live: Boolean, permissions: WelcomePermissions, skip: Boolean = false): OnboardingProgress {
        val decisions = if (skip) skipped + step else skipped - step
        val next = WelcomeStep.entries.drop(step.ordinal + 1).firstOrNull {
            it !in permissionSteps || live && !permissions.grants(it) && it !in decisions
        } ?: WelcomeStep.READY
        return OnboardingProgress(next, skipped = decisions)
    }

    fun returned(permissions: WelcomePermissions): OnboardingProgress =
        if (permissions.grants(step)) advance(true, permissions) else this

    fun back(live: Boolean): OnboardingProgress {
        val previous = WelcomeStep.entries.take(step.ordinal).lastOrNull {
            live || it !in permissionSteps
        } ?: WelcomeStep.MEET
        return OnboardingProgress(previous, skipped = skipped)
    }

    fun activation(live: Boolean, agreed: Boolean, hasApps: Boolean, permissions: WelcomePermissions): WelcomeActivation {
        val monitor = live && agreed && hasApps && permissions.usage && WelcomeStep.USAGE !in skipped
        return WelcomeActivation(
            monitor,
            monitor && permissions.overlay && WelcomeStep.OVERLAY !in skipped,
            monitor && permissions.notifications && WelcomeStep.NOTIFICATIONS !in skipped,
        )
    }

    companion object {
        private val permissionSteps = setOf(WelcomeStep.USAGE, WelcomeStep.OVERLAY, WelcomeStep.NOTIFICATIONS)
        val Saver = listSaver<OnboardingProgress, Int>(
            save = { listOf(it.step.ordinal, if (it.attempted) 1 else 0) + it.skipped.map(WelcomeStep::ordinal) },
            restore = { OnboardingProgress(WelcomeStep.entries[it[0]], it[1] == 1,
                it.drop(2).map { index -> WelcomeStep.entries[index] }.toSet()) },
        )
    }
}

package com.cliperoo.app.wellbeing

import android.content.Intent
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.ClipperMood
import com.cliperoo.app.core.LocalState
import com.cliperoo.app.core.LocalStore
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.WellbeingGateway
import com.cliperoo.app.core.WellbeingState
import com.cliperoo.app.data.DemoSocial
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * Verifies Phase 2 integration between [AppController] (serialized IO refreshes via `reads` Mutex
 * and `Dispatchers.IO`), [WellbeingCoordinator], [DemoSocial], and isolated local demo storage.
 */
class WellbeingIntegrationTest {

    private class MemoryLocalStore(
        var saved: LocalState = LocalState(),
    ) : LocalStore {
        override fun load(): LocalState = saved
        override fun save(state: LocalState) {
            saved = state
        }
    }

    private class FakeAccessChecker(
        var status: UsageAccessStatus = UsageAccessStatus.GRANTED,
    ) : UsageAccessChecker {
        override fun checkUsageAccess(): UsageAccessStatus = status
        override fun createUsageAccessSettingsIntent(): Intent =
            error("Not invoked in JVM tests")
        override fun isNotificationPermissionGranted(): Boolean = true
        override fun createNotificationSettingsIntent(): Intent =
            error("Not invoked in JVM tests")
    }

    private class FakeEventSource : UsageEventSource {
        var events: List<UsageEventRecord> = emptyList()
        override fun queryEvents(
            startMs: Long,
            endMs: Long,
            sanityLookbackStartMs: Long,
        ): UsageQueryResult = UsageQueryResult(
            events = events.filter { it.timestampMs in startMs..endMs },
            hadAnyEventsInWindow = events.any { it.timestampMs in startMs..endMs },
            hadAnySystemEventsInSanityWindow = true,
            queryFailed = false,
        )
    }

    private class FakeClock(
        var nowMs: Long,
        var elapsedMs: Long = 10_000L,
    ) : SystemClockProvider {
        override fun currentTimeMillis(): Long = nowMs
        override fun elapsedRealtimeMillis(): Long = elapsedMs
        override fun bootCount(): Int = 1
        override fun zoneId(): ZoneId = ZoneId.of("UTC")

        fun advanceMinutes(minutes: Long) {
            val delta = minutes * 60_000L
            nowMs += delta
            elapsedMs += delta
        }
    }

    private class TestLiveWellbeingGateway(
        private val coordinator: WellbeingCoordinator,
        private val onReadThreadObserved: (Thread) -> Unit,
    ) : WellbeingGateway {
        override val mode: Mode = Mode.LIVE

        override fun read(selectedApps: Set<String>, previous: WellbeingState): WellbeingState {
            onReadThreadObserved(Thread.currentThread())
            return coordinator.evaluateBlocking(
                selectedApps = selectedApps,
                previous = previous,
                isAppInForeground = true,
                notifyIfEligible = false,
            ).wellbeing
        }

        override fun simulate(previous: WellbeingState, delta: Int): WellbeingState = previous
    }

    @Test
    fun appControllerSerializesLiveUsageOffCallerThreadWithoutMixingDemoState() = runBlocking {
        val callerThread = Thread.currentThread()
        val observedThreads = mutableListOf<Thread>()
        val store = MemoryLocalStore(LocalState(wellbeing = WellbeingState(strain = 44, available = true)))
        val checkpointStore = InMemoryCheckpointStore()
        val access = FakeAccessChecker(UsageAccessStatus.DENIED)
        val source = FakeEventSource()
        val clock = FakeClock(1_700_000_000_000L)

        val coordinator = WellbeingCoordinator(access, source, checkpointStore, clock)
        val gateway = TestLiveWellbeingGateway(coordinator) { observedThreads.add(it) }

        val ioParentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = AppController(store, gateway, DemoSocial(), ioParentScope)
            assertEquals(Mode.LIVE, controller.wellbeing.mode)
            assertEquals(Mode.DEMO, controller.social.mode)
            assertFalse(controller.state.value.wellbeing.available)

            // Denied permission keeps available = false and ignores demo simulate().
            controller.refresh()
            ioParentScope.coroutineContext.job.children.toList().joinAll()
            assertFalse(controller.state.value.wellbeing.available)
            assertEquals(0, controller.state.value.wellbeing.strain)

            controller.simulate(50)
            assertEquals(0, controller.state.value.wellbeing.strain)

            // Grant permission and toggle a distracting app (toggleApp triggers serialized refresh).
            access.status = UsageAccessStatus.GRANTED
            controller.toggleApp("com.instagram.android")
            ioParentScope.coroutineContext.job.children.toList().joinAll()
            assertTrue(controller.state.value.wellbeing.available)
            assertEquals(0, controller.state.value.wellbeing.strain)

            // Simulate 35 min real Instagram usage and resume.
            val start = clock.nowMs
            source.events = listOf(
                UsageEventRecord("com.instagram.android", "Main", start + 60_000L, UsageTransitionType.FOREGROUND_RESUMED),
                UsageEventRecord("com.instagram.android", "Main", start + 36 * 60_000L, UsageTransitionType.FOREGROUND_PAUSED),
            )
            clock.advanceMinutes(37)

            controller.refresh()
            ioParentScope.coroutineContext.job.children.toList().joinAll()
            assertTrue(controller.state.value.wellbeing.available)
            assertEquals(ClipperMood.FRUSTRATED, controller.state.value.wellbeing.mood)

            // Demo social remains usable independently of LIVE wellbeing.
            controller.demoClip()
            assertEquals(1, controller.state.value.archive.size)

            // Demo wellbeing in LocalStore was never overwritten by LIVE reads.
            assertEquals(44, store.saved.wellbeing.strain)
            assertTrue(observedThreads.isNotEmpty())
            assertTrue(observedThreads.all { it !== callerThread })

            // Restart AppController after 2.5h away from Instagram -> recovers naturally to HAPPY.
            clock.advanceMinutes(150)
            val restartedCoordinator = WellbeingCoordinator(access, source, checkpointStore, clock)
            val restartedGateway = TestLiveWellbeingGateway(restartedCoordinator) { observedThreads.add(it) }
            val restartedController = AppController(store, restartedGateway, DemoSocial(), ioParentScope)

            restartedController.refresh()
            ioParentScope.coroutineContext.job.children.toList().joinAll()
            assertTrue(restartedController.state.value.wellbeing.available)
            assertEquals(ClipperMood.HAPPY, restartedController.state.value.wellbeing.mood)
            assertEquals(0, restartedController.state.value.wellbeing.strain)
        } finally {
            ioParentScope.cancel()
        }
    }
}

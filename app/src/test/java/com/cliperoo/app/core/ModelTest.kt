package com.cliperoo.app.core
import com.cliperoo.app.wellbeing.DemoWellbeing
import org.junit.Assert.*
import org.junit.Test
class ModelTest {
    @Test fun strainIsBoundedAndReversible() {
        val engine=DemoWellbeing()
        val tired=engine.simulate(WellbeingState(),150)
        assertEquals(ClipperMood.EXHAUSTED,tired.mood)
        assertEquals(0,tired.condition)
        assertEquals(ClipperMood.HAPPY,engine.simulate(tired,-150).mood)
    }
    @Test fun snapshotSurvivesPaperEdit() {
        val original=Profile(paper=Paper(stickers=listOf(Sticker("moon",.2f,.3f))))
        val snapshot=original.snapshot()
        val edited=original.copy(paper=Paper(stickers=emptyList()))
        assertEquals(1,snapshot.paper.stickers.size)
        assertTrue(edited.paper.stickers.isEmpty())
    }
}

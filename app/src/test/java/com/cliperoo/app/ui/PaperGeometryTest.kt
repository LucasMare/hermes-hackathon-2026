package com.cliperoo.app.ui

import androidx.compose.ui.unit.dp
import com.cliperoo.app.core.PaperGeometry
import com.cliperoo.app.ui.components.notebookGeometry
import org.junit.Assert.*
import org.junit.Test

class PaperGeometryTest {
    @Test fun notebookReusesTheResponsiveDeskDimensions() {
        assertEquals(PaperGeometry(317, 575), notebookGeometry(360.dp, 660.dp))
        assertEquals(PaperGeometry(380, 745), notebookGeometry(432.dp, 830.dp))
        assertEquals(PaperGeometry(550, 227), notebookGeometry(800.dp, 300.dp))
    }
}

package com.cliperoo.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.cliperoo.app.core.ClipEvent
import com.cliperoo.app.core.Paper
import com.cliperoo.app.core.PaperSnapshot
import com.cliperoo.app.core.Sticker
import com.cliperoo.app.core.WellbeingState
import com.cliperoo.app.ui.components.ClipperDialogueCard
import com.cliperoo.app.ui.components.PaperSheet
import com.cliperoo.app.ui.components.clipperDialogue
import com.cliperoo.app.ui.theme.CliperooTheme

@Preview(showBackground = true)
@Composable
private fun PreviewPaperHappy() {
    CliperooTheme {
        PaperSheet(
            paper = Paper(
                style = "cream",
                stickers = listOf(
                    Sticker("moon", 0.14f, 0.24f, -8f),
                    Sticker("coffee", 0.48f, 0.42f, 6f)
                )
            ),
            wellbeing = WellbeingState(strain = 8, available = true),
            signatureId = "moon",
            ownerName = "Elena"
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewPaperExhausted() {
    CliperooTheme {
        PaperSheet(
            paper = Paper(
                style = "rose",
                stickers = listOf(
                    Sticker("cat", 0.22f, 0.30f, -6f),
                    Sticker("music", 0.56f, 0.54f, 8f)
                )
            ),
            wellbeing = WellbeingState(strain = 88, available = true),
            signatureId = "flower",
            ownerName = "Elena"
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewClipperDialogue() {
    CliperooTheme {
        val state = WellbeingState(strain = 58, available = true)
        ClipperDialogueCard(
            wellbeing = state,
            dialogue = clipperDialogue(
                wellbeing = state,
                userName = "Elena",
                selectedAppsCount = 2,
                isRecovering = false
            )
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewArchivePair() {
    val event = ClipEvent(
        id = "preview-1",
        createdAt = 1765500000000L,
        own = PaperSnapshot("u1", "Elena", "moon", Paper("cream", listOf(Sticker("moon", 0.2f, 0.3f, -6f)))),
        other = PaperSnapshot("u2", "Demo friend", "cat", Paper("sage", listOf(Sticker("cat", 0.35f, 0.45f, 5f))))
    )
    CliperooTheme {
        PaperSheet(
            paper = event.other.paper,
            wellbeing = WellbeingState(),
            signatureId = event.other.signature,
            ownerName = event.other.name,
            showClipper = false,
            compact = true
        )
    }
}

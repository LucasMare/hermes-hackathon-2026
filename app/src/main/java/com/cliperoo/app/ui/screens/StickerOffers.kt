package com.cliperoo.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.cliperoo.app.core.*
import com.cliperoo.app.data.ReceivedStickers
import com.cliperoo.app.ui.components.PhotoBadge
import com.cliperoo.app.ui.theme.stickerLabel

@Composable
internal fun StickerOfferPicker(snapshot: PaperSnapshot, close: () -> Unit, choose: (StickerGift?) -> Unit) {
    val paper = snapshot.paper
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Offer a sticker") },
        text = {
            Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                OfferChoice("No sticker", snapshot.gift == null) { choose(null) }
                paper.photos.forEachIndexed { index, photo ->
                    val gift = StickerGift(StickerGift.Kind.PHOTO, index)
                    OfferChoice("Photo sticker ${index + 1}", snapshot.gift == gift, photo.image) { choose(gift) }
                }
                paper.stickers.forEachIndexed { index, sticker ->
                    val gift = StickerGift(StickerGift.Kind.STICKER, index)
                    OfferChoice(stickerName(sticker.id), snapshot.gift == gift) { choose(gift) }
                }
            }
        },
        confirmButton = { TextButton(close) { Text("Close") } }
    )
}

@Composable
private fun OfferChoice(label: String, selected: Boolean, photo: StickerImage? = null, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = choose),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RadioButton(selected, onClick = null)
        if (photo != null) PhotoBadge(photo, Modifier.size(36.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun OfferedSticker(snapshot: PaperSnapshot) {
    val gift = snapshot.gift
    val photo = if (gift != null) snapshot.collectedPhoto() else null
    val symbol = if (gift != null) snapshot.collectedSticker() else null
    Row(Modifier.heightIn(min = 38.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (photo != null) PhotoBadge(photo, Modifier.size(30.dp))
        Text(when {
            photo != null -> "Photo sticker"
            symbol != null -> stickerName(symbol)
            else -> "No sticker offered"
        }, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun ReceivedStickerPicker(
    assets: ReceivedStickers?, error: Boolean, close: () -> Unit, place: (StickerImage?, String?) -> Unit
) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Received stickers") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (assets == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (assets.photos.isEmpty() && assets.symbols.isEmpty()) Text("No stickers received yet.")
                else {
                    assets.photos.forEachIndexed { index, photo ->
                        TextButton({ place(photo, null) }) {
                            PhotoBadge(photo, Modifier.size(40.dp))
                            Text("Place photo sticker ${index + 1}", Modifier.padding(start = 8.dp))
                        }
                    }
                    assets.symbols.forEach { id ->
                        TextButton({ place(null, id) }) { Text("Place ${stickerName(id)}") }
                    }
                }
                if (error) Text("Remove a placed sticker to make room.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(close) { Text("Close") } }
    )
}

private fun stickerName(id: String) = "${stickerCatalog[id].orEmpty()} ${stickerLabel(id)}"

package com.cliperoo.app.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import com.cliperoo.app.core.StickerImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PhotoBadge(image: StickerImage, modifier: Modifier = Modifier) {
    key(image.id) {
        var bitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(image) {
            bitmap = withContext(Dispatchers.Default) {
                val bytes = image.bytes()
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
            failed = bitmap == null
        }
        val loaded = bitmap
        if (loaded == null) Text(if (failed) "Invalid image" else "…", modifier)
        else Image(loaded, "Photo sticker", modifier)
    }
}

package com.cliperoo.app.ui.components

import android.content.Context
import androidx.annotation.DrawableRes
import com.cliperoo.app.R
import com.cliperoo.app.core.ClipperMood

enum class ClipperMaterial(val title: String) {
    PLASTIC("Plastic Clipper"),
    WOODEN("Wooden Clipper");

    val alternative: ClipperMaterial
        get() = if (this == PLASTIC) WOODEN else PLASTIC
}

internal object ClipperAppearance {
    private const val MATERIAL = "clipper_material"

    private fun preferences(context: Context) =
        context.getSharedPreferences("cliperoo_ui", Context.MODE_PRIVATE)

    fun read(context: Context): ClipperMaterial {
        val stored = preferences(context).getString(MATERIAL, null)
        return ClipperMaterial.entries.firstOrNull { it.name == stored } ?: ClipperMaterial.PLASTIC
    }

    fun save(context: Context, material: ClipperMaterial) {
        preferences(context).edit().putString(MATERIAL, material.name).apply()
    }
}

@DrawableRes
internal fun clipperDrawableFor(mood: ClipperMood, material: ClipperMaterial): Int = when (material) {
    ClipperMaterial.PLASTIC -> when (mood) {
        ClipperMood.HAPPY -> R.drawable.clipper_plastic_happy
        ClipperMood.RESTLESS -> R.drawable.clipper_plastic_restless
        ClipperMood.FRUSTRATED -> R.drawable.clipper_plastic_frustrated
        ClipperMood.EXHAUSTED -> R.drawable.clipper_plastic_exhausted
    }
    ClipperMaterial.WOODEN -> when (mood) {
        ClipperMood.HAPPY -> R.drawable.clipper_wooden_happy
        ClipperMood.RESTLESS -> R.drawable.clipper_wooden_restless
        ClipperMood.FRUSTRATED -> R.drawable.clipper_wooden_frustrated
        ClipperMood.EXHAUSTED -> R.drawable.clipper_wooden_exhausted
    }
}

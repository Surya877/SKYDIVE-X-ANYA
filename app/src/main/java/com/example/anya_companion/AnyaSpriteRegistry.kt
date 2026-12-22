package com.example.anya_companion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.DrawableRes
import com.example.R
import com.example.voice_engine.AnyaEmotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class AnyaPoseKey(
    val storageKey: String,
    val label: String,
    @DrawableRes val defaultDrawableRes: Int,
) {
    NEUTRAL("neutral", "Calm", R.drawable.anya_sprite_neutral),
    HAPPY("happy", "Happy", R.drawable.anya_sprite_happy),
    EXCITED("excited", "Excited", R.drawable.anya_sprite_excited),
    PLAYFUL("playful", "Playful", R.drawable.anya_sprite_playful),
    SHY("shy", "Shy", R.drawable.anya_sprite_shy),
    CURIOUS("curious", "Curious", R.drawable.anya_sprite_curious),
    PROUD("proud", "Proud", R.drawable.anya_sprite_proud),
    CONFUSED("confused", "Confused", R.drawable.anya_sprite_confused),
    SURPRISED("surprised", "Surprised", R.drawable.anya_sprite_surprised),
    SLEEPY("sleepy", "Sleepy", R.drawable.anya_sprite_sleepy),
    SAD("sad", "Sad", R.drawable.anya_sprite_sad),
    WORRIED("worried", "Worried", R.drawable.anya_sprite_worried),
    ANNOYED("annoyed", "Smug / Annoyed", R.drawable.anya_sprite_annoyed),
    WALK("walk", "Walking", R.drawable.anya_sprite_walk),
    PEEK_EDGE("peek_edge", "Peek Edge", R.drawable.anya_sprite_peek_edge),
    ;

    companion object {
        fun forEmotion(emotion: AnyaEmotion): AnyaPoseKey = when (emotion) {
            AnyaEmotion.NEUTRAL -> NEUTRAL
            AnyaEmotion.HAPPY -> HAPPY
            AnyaEmotion.EXCITED -> EXCITED
            AnyaEmotion.PLAYFUL -> PLAYFUL
            AnyaEmotion.SHY -> SHY
            AnyaEmotion.CURIOUS -> CURIOUS
            AnyaEmotion.PROUD -> PROUD
            AnyaEmotion.CONFUSED -> CONFUSED
            AnyaEmotion.SURPRISED -> SURPRISED
            AnyaEmotion.SLEEPY -> SLEEPY
            AnyaEmotion.SAD -> SAD
            AnyaEmotion.WORRIED -> WORRIED
        }
    }
}

enum class CompanionPreviewMode(val label: String) {
    LIVE("Live"),
    WALK("Walk"),
    PEEK("Peek Mode"),
}

/**
 * Resolves built-in transparent Eden Academy Anya sprites with optional user-imported
 * custom PNG/WebP overrides stored safely inside app-private filesDir.
 * Removing custom sprites never breaks the app; it cleanly falls back to bundled art.
 */
class AnyaSpritePackManager(context: Context) {
    private val packDir = File(context.applicationContext.filesDir, "anya_custom_pack").apply { mkdirs() }

    fun customFileFor(key: AnyaPoseKey): File = File(packDir, "${key.storageKey}.png")

    fun scanCustomOverrides(): Map<AnyaPoseKey, String> {
        val map = mutableMapOf<AnyaPoseKey, String>()
        AnyaPoseKey.entries.forEach { key ->
            val file = customFileFor(key)
            if (file.exists() && file.length() > 100L) {
                map[key] = file.absolutePath
            }
        }
        return map
    }

    suspend fun importCustomSprite(
        context: Context,
        poseKey: AnyaPoseKey,
        sourceUri: Uri,
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val stream = context.contentResolver.openInputStream(sourceUri)
                ?: return@withContext Result.failure(IllegalStateException("Could not open selected image."))
            val decoded = stream.use { BitmapFactory.decodeStream(it) }
                ?: return@withContext Result.failure(IllegalStateException("Unsupported image format. Choose a transparent PNG or WebP."))

            val maxSide = 512
            val scale = minOf(1f, maxSide.toFloat() / maxOf(decoded.width, decoded.height).coerceAtLeast(1))
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            } else {
                decoded
            }

            val dest = customFileFor(poseKey)
            FileOutputStream(dest).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
            Result.success(dest.absolutePath)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun deleteCustomSprite(poseKey: AnyaPoseKey) {
        customFileFor(poseKey).delete()
    }

    fun clearAllCustomSprites() {
        packDir.listFiles()?.forEach { it.delete() }
    }
}

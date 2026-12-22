package com.example.ui.companion

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.anya_companion.AnyaPoseKey
import java.io.File

/**
 * Renders either a user-imported custom transparent PNG/WebP sprite or the verified
 * bundled Eden Academy Anya drawable fallback—gracefully handling missing/removed files.
 */
@Composable
fun AnyaSpriteImage(
    poseKey: AnyaPoseKey,
    customSpritePaths: Map<AnyaPoseKey, String>,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val customPath = customSpritePaths[poseKey]
    val customBitmap = remember(customPath) {
        if (customPath.isNullOrBlank()) {
            null
        } else {
            val file = File(customPath)
            if (file.exists() && file.length() > 100L) {
                runCatching { BitmapFactory.decodeFile(customPath)?.asImageBitmap() }.getOrNull()
            } else {
                null
            }
        }
    }

    if (customBitmap != null) {
        Image(
            bitmap = customBitmap,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
        )
    } else {
        Image(
            painter = painterResource(id = poseKey.defaultDrawableRes),
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
        )
    }
}

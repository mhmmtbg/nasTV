package com.mhmmtbg.nastv.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import coil.transform.Transformation

/** Geçişin yönü: yalnız alt, ya da sol + alt (yazının üstüne geldiği geniş düzen). */
enum class Fade { Bottom, StartBottom }

/**
 * Zemine doğru kaybolma, görselin içine bir kez işlenir ve önbelleğe öyle girer.
 * Ekranda tek bir resim çizilir; her karede üst üste yarı saydam katman boyanmaz (TV'de akıcılık).
 */
private class FadeTransformation(private val bg: Int, private val fade: Fade) : Transformation {
    override val cacheKey = "fade-${fade.name}-$bg"

    private fun a(alpha: Float) = (bg and 0x00FFFFFF) or ((alpha * 255).toInt() shl 24)

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val w = input.width.toFloat(); val h = input.height.toFloat()
        val out = Bitmap.createBitmap(input.width, input.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        c.drawBitmap(input, 0f, 0f, p)
        if (fade == Fade.StartBottom) {
            p.shader = LinearGradient(
                0f, 0f, w, 0f, intArrayOf(a(1f), a(.78f), a(.3f), a(0f)), floatArrayOf(0f, .3f, .58f, .85f), Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, 0f, w, h, p)
        }
        p.shader = LinearGradient(
            0f, 0f, 0f, h, intArrayOf(a(0f), a(.3f), a(1f)),
            if (fade == Fade.Bottom) floatArrayOf(.4f, .65f, 1f) else floatArrayOf(.35f, .7f, 1f), Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 0f, w, h, p)
        return out
    }
}

@Composable
fun FadedImage(url: String?, fade: Fade, modifier: Modifier = Modifier, into: Color = pal.bg, alignment: Alignment = Alignment.TopCenter) {
    if (url == null) return
    val ctx = LocalContext.current
    val req = remember(url, fade, into) {
        ImageRequest.Builder(ctx).data(url).transformations(FadeTransformation(into.toArgb(), fade)).build()
    }
    AsyncImage(req, null, contentScale = ContentScale.Crop, alignment = alignment, modifier = modifier)
}

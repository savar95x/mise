@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/** Poster cache: downloaded once to disk, decoded at the size shown, kept in memory. */
object Images {
    private val mem = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val gate = Semaphore(4)
    private val failed = HashMap<String, Long>()
    private const val RETRY_MS = 10 * 60_000L

    private fun file(ctx: Context, url: String) = File(File(ctx.cacheDir, "images").apply { mkdirs() }, "${url.hashCode().toUInt()}.img")

    /** Screenshot tests: no network. */
    @Volatile var offline = false

    /** Screenshot tests: a stand-in poster for the story card. */
    @Volatile var fake: ((String) -> Bitmap?)? = null

    fun cached(url: String, px: Int): Bitmap? = fake?.let { f -> if (url.isBlank()) null else f(url) } ?: mem.get("$url@$px")

    suspend fun load(ctx: Context, url: String, px: Int): Bitmap? = withContext(Dispatchers.IO) {
        fake?.let { return@withContext it(url) }
        if (url.isBlank() || offline) return@withContext null
        val key = "$url@$px"
        mem.get(key)?.let { return@withContext it }
        val failedAt = synchronized(failed) { failed[url] }
        if (failedAt != null && System.currentTimeMillis() - failedAt < RETRY_MS) return@withContext null
        val f = file(ctx, url)
        var bmp = if (f.exists() && f.length() > 0) runCatching { decode(f, px) }.getOrNull() else null
        if (bmp == null) {
            f.delete()
            gate.withPermit { runCatching { Http.download(url, f) } }
            bmp = runCatching { decode(f, px) }.getOrNull()
            if (bmp == null) f.delete()
        }
        synchronized(failed) { if (bmp == null) failed[url] = System.currentTimeMillis() else failed.remove(url) }
        if (bmp != null) mem.put(key, bmp)
        bmp
    }

    /** Decodes with the largest power-of-two subsampling that keeps the width at least [px]. */
    private fun decode(f: File, px: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        if (o.outWidth <= 0) return null
        var sample = 1
        while (o.outWidth / (sample * 2) >= px) sample *= 2
        return BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}

@Composable
private fun rememberImage(url: String, px: Int): ImageBitmap? {
    val ctx = LocalContext.current
    val inPreview = LocalInspectionMode.current
    val image by produceState(Images.cached(url, px)?.asImageBitmap(), url, px) {
        value = Images.cached(url, px)?.asImageBitmap()
        if (value == null && !inPreview && url.isNotBlank()) value = Images.load(ctx, url, px)?.asImageBitmap()
    }
    return image
}

/** 2:3 poster with rounded corners; a tonal tile with the title while loading or if there's none. */
@Composable
fun Poster(title: Title?, width: Dp, modifier: Modifier = Modifier, corner: Dp = 10.dp, showName: Boolean = true) {
    val height = width * 1.5f
    val density = androidx.compose.ui.platform.LocalDensity.current
    val px = with(density) { width.roundToPx() }
    val url = title?.poster.orEmpty()
    key(url) {
        val img = rememberImage(url, px)
        Box(
            modifier.size(width, height).clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Crossfade(img, label = "poster") { b ->
                if (b != null) {
                    Image(b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (showName && width >= 72.dp && title != null) {
                            Text(
                                title.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 4,
                                modifier = Modifier.padding(8.dp),
                            )
                        } else {
                            Icon(
                                if (title?.kind == Kind.TV) Icons.Rounded.Tv else Icons.Rounded.Movie,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The poster at the full width of the screen, cropped from the top, for the title page's header. Loaded at that
 * width (the cache keeps a copy per size). Until it arrives, a plain tonal block.
 */
@Composable
fun PosterBackdrop(title: Title, modifier: Modifier = Modifier, blur: Dp = 0.dp) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        val px = with(androidx.compose.ui.platform.LocalDensity.current) { maxWidth.roundToPx() }
        key(title.poster) {
            val img = rememberImage(title.poster, px)
            Crossfade(img, label = "backdrop", modifier = Modifier.fillMaxSize()) { b ->
                if (b != null) {
                    Image(b, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize().blur(blur))
                } else {
                    Box(Modifier.fillMaxSize())
                }
            }
        }
    }
}

/**
 * The poster on its own, sharp: tap the title page's header. Shown no bigger than 2.5× its real pixels (and never
 * wider than the screen allows), so a small Wikipedia poster comes up small and clean instead of big and soft. A
 * plain full-screen layer, not a sheet; a tap anywhere or Back closes it.
 */
@Composable
fun PosterViewer(title: Title, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        var shown by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(Unit) { shown = true }
        val grow by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0.9f, androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 400f), label = "grow")
        val fade by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, label = "fade")
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier.fillMaxSize()
                .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.85f * fade))
                .clickable(interactionSource = null, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            // Decoded at about the screen's width at most: the real pixels of any poster smaller than that.
            val img = key(title.poster) { rememberImage(title.poster, with(density) { maxWidth.roundToPx() }) }
            if (img != null) {
                val natural = with(density) { (img.width * 2.5f).toDp() }
                val w = natural.coerceIn(160.dp, maxWidth * 0.86f)
                Image(
                    img,
                    contentDescription = title.name + " poster",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(w, w * img.height / img.width)
                        .graphicsLayer { scaleX = grow; scaleY = grow; alpha = fade }
                        .clip(RoundedCornerShape(16.dp)),
                )
            }
        }
    }
}

/**
 * The poster, cropped wide and heavily blurred, as a backdrop (Wikipedia has posters, not stills). Blur needs
 * Android 12+; older phones just get the plain surface.
 */
@Composable
fun PosterGlow(title: Title, modifier: Modifier = Modifier) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || title.poster.isBlank()) return
    key(title.poster) {
        val img = rememberImage(title.poster, 200)
        Crossfade(img, label = "glow", modifier = modifier) { b ->
            if (b != null) {
                Image(
                    b, contentDescription = null, contentScale = ContentScale.Crop, alpha = 0.6f,
                    modifier = Modifier.fillMaxSize().blur(40.dp, BlurredEdgeTreatment.Rectangle),
                )
            } else {
                Box(Modifier.fillMaxSize())
            }
        }
    }
}

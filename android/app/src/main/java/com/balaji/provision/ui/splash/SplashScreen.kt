package com.balaji.provision.ui.splash

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.balaji.provision.R
import com.balaji.provision.ui.components.rememberReduceMotion
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.theme.BrandOrange
import kotlin.math.max

/**
 * The store's logo animation (owner's video, 2026-12-22), over the live app. Navigation and data
 * loading go on underneath, and a tap skips it.
 *
 * The page behind the video is its own orange, so there is no flash before its first frame. With
 * the phone's animations switched off, the finished logo is shown instead.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val finished by rememberUpdatedState(onFinished)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BrandOrange)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = tr("Skip")
            ) { finished() },
        contentAlignment = Alignment.Center
    ) {
        if (rememberReduceMotion()) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(320.dp)
            )
        } else {
            AndroidView(
                factory = { context -> OpeningVideo(context) { finished() } },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Plays the opening animation once, filling the screen. Any problem ends it instead of waiting. */
private class OpeningVideo(
    context: Context,
    private val onEnd: () -> Unit
) : TextureView(context), TextureView.SurfaceTextureListener {

    private var player: MediaPlayer? = null

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        fill(width, height)
        try {
            player = MediaPlayer().apply {
                resources.openRawResourceFd(R.raw.opening_animation).use {
                    setDataSource(it.fileDescriptor, it.startOffset, it.length)
                }
                setSurface(Surface(texture))
                setOnPreparedListener { start() }
                setOnCompletionListener { onEnd() }
                setOnErrorListener { _, _, _ -> onEnd(); true }
                prepareAsync()
            }
        } catch (_: Exception) {
            onEnd()
        }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) =
        fill(width, height)

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        player?.release()
        player = null
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    /** The video is stretched to the view by default; this undoes that and crops instead. */
    private fun fill(width: Int, height: Int) {
        val (scaleX, scaleY) = cropScale(width, height)
        setTransform(Matrix().apply { setScale(scaleX, scaleY, width / 2f, height / 2f) })
    }
}

private const val VIDEO_WIDTH = 1080f
private const val VIDEO_HEIGHT = 1920f

/** How much a stretched 9:16 video has to grow each way to fill the screen in its own shape. */
internal fun cropScale(width: Int, height: Int): Pair<Float, Float> {
    if (width <= 0 || height <= 0) return 1f to 1f
    val scale = max(width / VIDEO_WIDTH, height / VIDEO_HEIGHT)
    return VIDEO_WIDTH * scale / width to VIDEO_HEIGHT * scale / height
}

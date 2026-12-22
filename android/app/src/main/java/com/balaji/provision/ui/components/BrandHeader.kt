package com.balaji.provision.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.balaji.provision.R
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.BrandOrange

/**
 * The store's orange header, the same on Home, on the sign-in pages and in the staff app. Its top
 * colour is the one painted behind the status bar, so the two meet without a line. [arc] is the
 * lighter circle on tall headers; on a short one it would show as a stray disc.
 */
fun Modifier.brandHeaderBackground(arc: Boolean = true): Modifier = drawBehind {
    drawRect(
        brush = Brush.verticalGradient(
            0.00f to BalajiDesign.HeaderTop,
            0.45f to BalajiDesign.HeaderMid,
            1.00f to BalajiDesign.HeaderBottom
        )
    )
    if (!arc) return@drawBehind
    // One soft lighter arc, low on the right.
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                BalajiDesign.Highlight.copy(alpha = 0.55f),
                BalajiDesign.Highlight.copy(alpha = 0f)
            ),
            center = Offset(size.width * 0.92f, size.height * 1.15f),
            radius = size.width * 0.72f
        )
    )
}

/** The store's logo on its own orange, as on the phone's home screen. Decorative. */
@Composable
fun StoreLogo(modifier: Modifier = Modifier, size: Dp = 64.dp) {
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(BrandOrange),
        contentAlignment = Alignment.Center
    ) {
        // The launcher artwork keeps a third of its square free around the logo.
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.requiredSize(size * 1.5f)
        )
    }
}

package com.balaji.provision.ui.manager

import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.components.StatusPill
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.balaji.provision.ui.i18n.LocalizedText as Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.BorderStroke
import com.balaji.provision.ui.components.liquidGlass
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.ManagerOrder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@Composable
internal fun OrderStatusChip(status: String) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (status) {
        "pending_review" -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        "accepted", "preparing" -> scheme.secondaryContainer to scheme.onSecondaryContainer
        "ready_for_dispatch", "out_for_delivery", "delivered" ->
            scheme.primaryContainer to scheme.onPrimaryContainer
        "rejected", "cancelled", "delivery_failed" -> scheme.errorContainer to scheme.onErrorContainer
        else -> scheme.surfaceVariant to scheme.onSurfaceVariant
    }
    StatusPill(
        text = statusLabel(status),
        containerColor = container,
        contentColor = content
    )
}

@Composable
internal fun ErrorBanner(message: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(BalajiDesign.RadiusControl)
    ) {
        Text(
            message,
            modifier = Modifier.padding(12.dp),
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
internal fun ManagerErrorState(message: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(36.dp)
            )
            Text(message, color = MaterialTheme.colorScheme.error)
            Button(onClick = onRetry) { Text("Retry") }
        }
    }
}

internal fun paymentLabel(order: ManagerOrder): String = when {
    order.paymentMethod == "cod" && order.paymentStatus == "paid" -> "COD paid"
    order.paymentMethod == "cod" -> "COD"
    order.paymentMethod == "online" -> "Online"
    else -> order.paymentMethod?.replaceFirstChar { it.uppercase() } ?: "Payment"
}

internal fun formatWhen(raw: String): String {
    if (raw.length < 19) return raw
    return runCatching {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val date = parser.parse(raw.take(19)) ?: return raw
        SimpleDateFormat("dd MMM, h:mm a", Locale.getDefault()).format(date)
    }.getOrDefault(raw)
}

/** Order states in the words used on the shop floor. */
internal fun statusLabel(status: String): String = when (status) {
    "pending_review" -> "New"
    "ready_for_dispatch" -> "Ready"
    "out_for_delivery" -> "On the way"
    "delivery_failed" -> "Not delivered"
    else -> status.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

/** The customer app's card: the same glass edge, corners and surface. */
@Composable
internal fun StaffCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(BalajiDesign.RadiusCard)
    val look = modifier.fillMaxWidth().liquidGlass(shape = shape, fill = MaterialTheme.colorScheme.surface)
    if (onClick == null) {
        Surface(modifier = look, shape = shape, color = Color.Transparent) { content() }
    } else {
        Surface(onClick = onClick, modifier = look, shape = shape, color = Color.Transparent) { content() }
    }
}

/** A few choices side by side, one of them on. Nothing is on while [selected] is null. */
@Composable
internal fun <T> ChoiceRow(
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            val chosen = value == selected
            Surface(
                selected = chosen,
                onClick = { onSelect(value) },
                shape = RoundedCornerShape(BalajiDesign.RadiusPill),
                color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                border = if (chosen) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentColor = if (chosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(label.length + 6f).heightIn(min = BalajiDesign.MinTouchTarget)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        label,
                        localize = false,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

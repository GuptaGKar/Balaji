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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
        text = status.replace('_', ' ').replaceFirstChar { it.uppercase() },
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

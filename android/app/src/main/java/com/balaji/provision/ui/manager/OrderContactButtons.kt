package com.balaji.provision.ui.manager

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.ManagerOrder
import com.balaji.provision.ui.components.copyAddress
import com.balaji.provision.ui.components.dial
import com.balaji.provision.ui.components.isMapPin
import com.balaji.provision.ui.components.openDirections
import com.balaji.provision.ui.components.telUri
import com.balaji.provision.ui.theme.BalajiDesign

/** Call, map and (on the detail sheet) copy buttons for one order. */
@Composable
internal fun OrderContactButtons(order: ManagerOrder, showCopy: Boolean = false) {
    val context = LocalContext.current
    val hasPin = isMapPin(order.lat, order.lng)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ContactButton(
                label = "Call",
                icon = Icons.Default.Phone,
                enabled = telUri(order.phone) != null,
                onClick = { dial(context, order.phone) },
                modifier = Modifier.weight(1f)
            )
            ContactButton(
                label = "Location",
                icon = Icons.Default.Map,
                enabled = hasPin,
                onClick = { openDirections(context, order.lat, order.lng, order.orderNumber) },
                modifier = Modifier.weight(1f)
            )
        }
        if (!hasPin) {
            Text(
                "No pinned map location. Use the address text.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (showCopy && order.addressLines.isNotBlank()) {
            TextButton(
                onClick = { copyAddress(context, order.addressLines) },
                modifier = Modifier.fillMaxWidth().heightIn(min = BalajiDesign.MinTouchTarget)
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Copy address")
            }
        }
    }
}

@Composable
private fun ContactButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = BalajiDesign.MinTouchTarget)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

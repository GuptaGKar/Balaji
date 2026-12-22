package com.balaji.provision.ui.manager

import com.balaji.provision.ui.theme.BalajiDesign
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.balaji.provision.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.balaji.provision.BuildConfig
import com.balaji.provision.domain.model.ManagerOrder

@Composable
internal fun OverviewTab(
    state: ManagerUiState,
    isManager: Boolean,
    onOpenOrders: () -> Unit,
    onOpenOrder: (ManagerOrder) -> Unit,
    onSeeItems: (String) -> Unit
) {
    val dashboardUrl = BuildConfig.STAFF_WEB_URL.trim().trimEnd('/')
    val context = LocalContext.current
    val recent = state.orders.take(5)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(
                    label = "Active orders",
                    value = state.activeOrderCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    label = "Waiting review",
                    value = state.pendingReviewCount.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(
                    label = "Ready to dispatch",
                    value = state.readyForDispatchCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    label = "Low stock items",
                    value = state.lowStock.size.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Recent orders",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onOpenOrders) { Text("View all") }
            }
        }
        if (recent.isEmpty()) {
            item {
                Text(
                    "No orders yet. New orders will appear here.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(recent, key = { it.id }) { order ->
                ManagerOrderCard(
                    order = order,
                    onClick = { onOpenOrder(order) },
                    onSeeItems = { onSeeItems(order.id) }
                )
            }
        }
        item {
            WebToolsCard(
                dashboardUrl = dashboardUrl,
                isManager = isManager,
                onOpen = { openInBrowser(context, it) }
            )
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        shape = RoundedCornerShape(BalajiDesign.RadiusCard)
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WebToolsCard(
    dashboardUrl: String,
    isManager: Boolean,
    onOpen: (String) -> Unit
) {
    Card(shape = RoundedCornerShape(BalajiDesign.RadiusCard)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Default.Store,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    "Store administration",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                if (isManager) {
                    "Add staff or riders, reset passwords, edit the catalogue, review reports " +
                        "and change store settings in the manager dashboard."
                } else {
                    "Catalogue, reports and store settings are available in the manager dashboard."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (dashboardUrl.isBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(BalajiDesign.RadiusControl)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            "The web dashboard address is not set in this build.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            } else {
                Button(
                    onClick = { onOpen(dashboardUrl) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        Icons.Default.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Open web dashboard")
                }
                if (isManager) {
                    OutlinedButton(
                        onClick = { onOpen("$dashboardUrl/staff") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Add staff or rider")
                    }
                }
            }
        }
    }
}

private fun openInBrowser(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No browser app found", Toast.LENGTH_SHORT).show()
    }
}

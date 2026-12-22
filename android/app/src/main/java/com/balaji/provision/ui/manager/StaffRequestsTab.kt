package com.balaji.provision.ui.manager

import com.balaji.provision.ui.theme.BalajiDesign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.i18n.LocalizedText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.balaji.provision.ui.theme.appColors

/**
 * Staff inbox for "please stock this" requests from customers. The app can accept or
 * reject a request; closing it as "added" needs the catalogue product, so that step
 * stays on the web dashboard where the product is created.
 */
@Composable
internal fun StaffRequestsTab(
    viewModel: com.balaji.provision.ui.requests.ProductRequestsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(Unit) { viewModel.load(staffView = true) }

    when {
        state.loading && state.requests.isEmpty() -> Box(Modifier.fillMaxSize()) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        }

        state.loadError != null && state.requests.isEmpty() -> Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = state.loadError.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
            Button(onClick = { viewModel.load(staffView = true) }) { Text("Retry") }
        }

        state.requests.isEmpty() -> Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("No product requests", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Customers can ask for a new item from the customer app.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(state.requests, key = { it.id }) { request ->
                Card(
                    shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = request.itemName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = request.status.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.appColors.accentText
                            )
                        }
                        Text(
                            text = listOfNotNull(
                                request.customerName ?: "Customer",
                                request.customerPhone
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        request.quantityText?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall)
                        }
                        request.note?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall)
                        }
                        if (request.status == "new") {
                            Row(
                                modifier = Modifier.padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { viewModel.update(request.id, "accepted", null) },
                                    enabled = state.actionId == null
                                ) { Text("Accept") }
                                OutlinedButton(
                                    onClick = { viewModel.update(request.id, "rejected", null) },
                                    enabled = state.actionId == null
                                ) { Text("Reject") }
                            }
                        } else if (request.status == "accepted") {
                            Text(
                                text = "Add it in the catalogue, then mark it added on the web dashboard.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        request.staffReply?.let {
                            Text(
                                text = "Reply: $it",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.appColors.accentText
                            )
                        }
                    }
                }
            }
        }
    }
}

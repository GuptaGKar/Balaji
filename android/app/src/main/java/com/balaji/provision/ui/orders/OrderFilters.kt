package com.balaji.provision.ui.orders

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.balaji.provision.ui.components.rememberReduceMotion
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.appColors
import com.balaji.provision.ui.i18n.LocalizedText as Text

/** The three views of the order list. [label] is an English key for `tr()`. */
enum class OrdersTab(val label: String) {
    ALL("All"),
    CURRENT("Current"),
    PREVIOUS("Previous")
}

/** Statuses the server never moves an order out of (see `order_transitions`). */
private val FinishedStatuses = setOf("delivered", "cancelled", "rejected", "delivery_failed")

/**
 * Whether an order is still in progress.
 *
 * Defined by what is finished rather than by a list of active statuses: a status added on the
 * server later is then shown as live instead of being filed silently under "Previous".
 */
fun isLiveOrder(status: String): Boolean = status.trim().lowercase() !in FinishedStatuses

/** The orders a tab shows, newest first whatever order the response arrived in. */
fun ordersFor(tab: OrdersTab, orders: List<OrderView>): List<OrderView> =
    orders
        .filter { order ->
            when (tab) {
                OrdersTab.ALL -> true
                OrdersTab.CURRENT -> isLiveOrder(order.status)
                OrdersTab.PREVIOUS -> !isLiveOrder(order.status)
            }
        }
        // PostgREST sends ISO-8601 in UTC, which sorts correctly as text.
        .sortedByDescending { it.createdAtRaw.orEmpty() }

/**
 * The order filter that sits in the Orders header band.
 *
 * Three equal slots, so the row cannot wrap or scroll: if a label is too long for its slot
 * (Hindi, or a large font size) the word is shortened and its count is always kept. Each slot is
 * a 48 dp target around a slimmer pill.
 */
@Composable
fun OrdersFilterTabs(
    selected: OrdersTab,
    countOf: (OrdersTab) -> Int,
    onSelect: (OrdersTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        OrdersTab.entries.forEach { tab ->
            val isSelected = tab == selected
            val content = if (isSelected) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(BalajiDesign.MinTouchTarget)
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { onSelect(tab) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .clip(RoundedCornerShape(BalajiDesign.RadiusPill))
                        .background(
                            if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        )
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = countOf(tab).toString(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = content,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Green dot marking an order in progress, with a slow pulse.
 *
 * Never the only signal: the card also carries the status chip in words, and the dot has its own
 * spoken label. Under reduced motion it is a steady dot.
 */
@Composable
fun LiveOrderDot(modifier: Modifier = Modifier) {
    val label = tr("Live order")
    val pulse = if (rememberReduceMotion()) null else rememberLivePulse()
    Box(
        modifier = modifier
            .size(8.dp)
            // Read in the draw phase, so the pulse never recomposes the card.
            .graphicsLayer { alpha = pulse?.value ?: 1f }
            .background(MaterialTheme.appColors.success, CircleShape)
            .semantics { contentDescription = label }
    )
}

@Composable
private fun rememberLivePulse(): State<Float> =
    rememberInfiniteTransition(label = "liveOrder").animateFloat(
        initialValue = 1f,
        targetValue = 0.6f,
        animationSpec = infiniteRepeatable(tween(1_100), RepeatMode.Reverse),
        label = "liveOrderPulse"
    )

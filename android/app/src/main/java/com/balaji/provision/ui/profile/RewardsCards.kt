package com.balaji.provision.ui.profile

import com.balaji.provision.ui.i18n.tr
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import com.balaji.provision.ui.theme.BalajiDesign
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.ReferralReward
import com.balaji.provision.domain.model.ScratchCard
import com.balaji.provision.domain.model.ScratchReveal
import com.balaji.provision.ui.components.liquidGlass
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.orders.formatOrderTimestamp
import com.balaji.provision.ui.rewards.RewardsUiState
import com.balaji.provision.ui.theme.appColors

@Composable
private fun RewardsGlassCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                fill = MaterialTheme.colorScheme.surface
            ),
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Divider(color = MaterialTheme.colorScheme.outlineVariant)
            content()
        }
    }
}

/**
 * Referral card: shares the customer's code, lets them enter a friend's code before
 * their first delivered order, and lists the personal coupons issued to them.
 */
@Composable
fun ReferralCard(
    state: RewardsUiState,
    onInputChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }
    var copiedCode by remember { mutableStateOf<String?>(null) }
    val referral = state.referral
    val code = referral?.code

    RewardsGlassCard(title = "Refer & earn", icon = Icons.Default.CardGiftcard) {
        when {
            state.isLoadingReferral && referral == null -> {
                LoadingRow("Loading referral details…")
            }
            state.referralError != null && referral == null -> {
                Text(
                    state.referralError,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
                TextButton(onClick = onRetry) { Text("Retry referral") }
            }
            referral == null -> {
                Text(
                    "Sign in to refer friends and collect reward coupons.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            !referral.enabled -> {
                Text(
                    "The referral programme is currently unavailable.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            else -> {
                Text(
                    "Share your code. Your friend gets a coupon after their first delivered order, and it counts towards your referral rewards.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (state.referralError != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            state.referralError,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onRetry) { Text("Retry") }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "Your referral code",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            code ?: "Unavailable",
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    if (!code.isNullOrBlank()) {
                                        clipboard?.setPrimaryClip(
                                            ClipData.newPlainText("Referral code", code)
                                        )
                                        copiedCode = code
                                    }
                                },
                                enabled = !code.isNullOrBlank(),
                                modifier = Modifier.semantics {
                                    contentDescription = "Copy referral code ${code.orEmpty()}"
                                }
                            ) {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (copiedCode == code) "Copied" else "Copy code")
                            }
                            OutlinedButton(
                                onClick = {
                                    if (!code.isNullOrBlank()) {
                                        val message =
                                            "Use my Balaji Provision referral code $code when you sign up. " +
                                                "You get a coupon after your first delivered order!"
                                        val send = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, message)
                                        }
                                        context.startActivity(
                                            Intent.createChooser(send, "Share referral code")
                                        )
                                    }
                                },
                                enabled = !code.isNullOrBlank()
                            ) {
                                Icon(
                                    Icons.Default.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Share code")
                            }
                        }
                        if (copiedCode == code && !code.isNullOrBlank()) {
                            Text(
                                "Referral code copied.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                Text(
                    "Friends joined: ${referral.pendingReferrals + referral.rewardedReferrals} · " +
                        "Orders delivered: ${referral.rewardedReferrals}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (referral.rewards.isNotEmpty()) {
                    Text(
                        "Your referral coupons",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    referral.rewards.forEach { reward ->
                        ReferralRewardRow(reward)
                    }
                }

                Divider(color = MaterialTheme.colorScheme.outlineVariant)

                when {
                    referral.enteredCode != null -> {
                        // Once a code is redeemed the entry form never comes back: the account
                        // is capped at one successful referral server-side, so the card states
                        // the outcome instead of offering another attempt.
                        Text(
                            "Referral Code",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Referral code applied: ${referral.enteredCode}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (referral.redemptionStatus == "rewarded" ||
                                referral.refereeRewardIssued
                            ) {
                                "Your welcome coupon has been issued. Find it in your coupon list at checkout."
                            } else {
                                "Your coupon and your friend's coupon will be issued after your first delivered order."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    referral.canEnterCode -> {
                        Text(
                            "Referral Code",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedTextField(
                            value = state.referralInput,
                            onValueChange = onInputChange,
                            label = { Text("Enter referral code") },
                            singleLine = true,
                            enabled = !state.isSubmittingReferral,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(BalajiDesign.RadiusCard)
                        )
                        Button(
                            onClick = onSubmit,
                            enabled = state.canEnterReferralCode &&
                                state.referralInput.trim().isNotEmpty(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    contentDescription = "Apply referral code"
                                }
                        ) {
                            if (state.isSubmittingReferral) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("Apply")
                            }
                        }
                    }
                    referral.hasDeliveredOrder -> {
                        Text(
                            "Referral codes can only be entered before your first delivered order.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!state.referralFeedback.isNullOrBlank()) {
                    Text(
                        state.referralFeedback,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.referralFeedbackIsError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.appColors.success
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ReferralRewardRow(reward: ReferralReward) {
    Surface(
        shape = RoundedCornerShape(BalajiDesign.RadiusControl),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    reward.roleLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    if (reward.isUsed) "Used" else "Available",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (reward.isUsed) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.appColors.success
                    }
                )
            }
            val discount = reward.discountLabel
            if (discount.isNotBlank()) {
                Text(
                    discount,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (reward.description.isNotBlank()) {
                Text(
                    reward.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (reward.couponCode != null) {
                Text(
                    "Coupon code: ${reward.couponCode}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            formatOrderTimestamp(reward.expiresAt, "d MMM yyyy")?.let { expiry ->
                Text(
                    "Expires $expiry",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Scratch-card progress, available cards, revealed rewards and reward coupon codes.
 *
 * Rendered inline as the "Scratch cards" block of the basket coupon panel. Since 2026-12-19 the
 * coupon panel is the single place customers see scratch cards and coupon rewards together; the
 * block used to sit in its own glass card on Profile, so this is a section (title + rows) rather
 * than a card nested inside the coupon card.
 */
@Composable
fun ScratchCardsSection(
    state: RewardsUiState,
    onScratch: (String) -> Unit,
    onRetry: () -> Unit,
    onDismissRevealed: () -> Unit,
    onClearFeedback: () -> Unit,
    onUseCoupon: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scratch = state.scratch
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            "Scratch cards",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        when {
            state.isLoadingScratch && scratch == null -> {
                LoadingRow("Loading scratch cards…")
            }
            state.scratchError != null && scratch == null -> {
                Text(
                    state.scratchError,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
                TextButton(onClick = onRetry) { Text("Retry scratch cards") }
            }
            scratch == null -> {
                Text(
                    "Sign in to collect scratch cards with your delivered orders.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            !scratch.enabled -> {
                Text(
                    "Scratch cards are paused right now. Check back later.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            else -> {
                Text(
                    "Earn a scratch card every ${scratch.ordersPerCard} delivered " +
                        (if (scratch.ordersPerCard == 1) "order." else "orders. Scratch it to win a single-use coupon."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val remaining = scratch.ordersUntilNext
                if (remaining != null) {
                    Text(
                        "Delivered orders: ${scratch.deliveredCount} · Next card in $remaining " +
                            (if (remaining == 1) "delivered order" else "delivered orders"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (scratch.availableCount > 0) {
                    Text(
                        "${scratch.availableCount} " +
                            if (scratch.availableCount == 1) {
                                "card ready to scratch"
                            } else {
                                "cards ready to scratch"
                            },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.appColors.success
                    )
                }

                if (state.scratchError != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            state.scratchError,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onRetry) { Text("Retry") }
                    }
                }

                state.revealed?.let { reveal ->
                    ScratchRevealCard(
                        reveal = reveal,
                        onUseCoupon = onUseCoupon,
                        onDismiss = onDismissRevealed
                    )
                }

                if (!state.scratchFeedback.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            state.scratchFeedback,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearFeedback) { Text("Dismiss") }
                    }
                }

                if (scratch.cards.isEmpty()) {
                    Text(
                        "No scratch cards yet. Keep ordering to earn your first one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Divider(color = MaterialTheme.colorScheme.outlineVariant)
                    scratch.cards.forEach { card ->
                        ScratchCardRow(
                            card = card,
                            isScratching = state.scratchingCardId == card.id,
                            canScratch = state.scratchingCardId == null,
                            onScratch = onScratch,
                            onUseCoupon = onUseCoupon
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScratchCardRow(
    card: ScratchCard,
    isScratching: Boolean,
    canScratch: Boolean,
    onScratch: (String) -> Unit,
    onUseCoupon: (String) -> Unit
) {
    val earned = formatOrderTimestamp(card.earnedAt, "d MMM yyyy")
    val usableCode = card.couponCode?.takeIf { card.isRevealed && !card.couponUsed }
    val applyLabel = tr("Apply")
    val scratchLabel = tr("Scratch now")
    // The whole card is the control: it scratches a new card and applies an opened one.
    val action = when {
        usableCode != null -> Modifier.clickable(role = Role.Button, onClickLabel = applyLabel) {
            onUseCoupon(usableCode)
        }
        !card.isRevealed -> Modifier.clickable(
            enabled = canScratch,
            role = Role.Button,
            onClickLabel = scratchLabel
        ) { onScratch(card.id) }
        else -> Modifier
    }
    Surface(
        shape = RoundedCornerShape(BalajiDesign.RadiusControl),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = action.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (!card.isRevealed) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Scratch card",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (earned != null) {
                            Text(
                                "Earned $earned",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    val label = if (isScratching) "Scratching…" else "Scratch now"
                    Button(
                        onClick = { onScratch(card.id) },
                        enabled = canScratch,
                        modifier = Modifier.semantics {
                            contentDescription = "Scratch card earned ${earned ?: "recently"}"
                        }
                    ) {
                        Text(label)
                    }
                }
            } else {
                Text(
                    card.rewardTitle?.takeIf { it.isNotBlank() } ?: "Scratch card reward",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val discount = card.rewardLabel
                if (discount.isNotBlank()) {
                    Text(
                        discount,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (card.couponCode != null) {
                    Text(
                        "Coupon code: ${card.couponCode}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    if (card.couponUsed) "Used" else "Tap to apply",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (card.couponUsed) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.appColors.success
                    }
                )
                formatOrderTimestamp(card.couponExpiresAt, "d MMM yyyy")?.let { expiry ->
                    Text(
                        "Expires $expiry",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ScratchRevealCard(
    reveal: ScratchReveal,
    onUseCoupon: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }
    var copied by remember(reveal.couponCode) { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        color = MaterialTheme.appColors.successContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "You won: ${reveal.rewardTitle?.takeIf { it.isNotBlank() } ?: "a reward"}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.appColors.onSuccessContainer
            )
            val discount = reveal.rewardLabel
            if (discount.isNotBlank()) {
                Text(
                    discount,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.appColors.onSuccessContainer
                )
            }
            if (reveal.couponCode != null) {
                Text(
                    "Coupon code: ${reveal.couponCode}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.appColors.onSuccessContainer
                )
            }
            formatOrderTimestamp(reveal.couponExpiresAt, "d MMM yyyy")?.let { expiry ->
                Text(
                    "Expires $expiry",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.appColors.onSuccessContainer
                )
            }
            Text(
                "You can use this coupon once. It is saved with your coupons.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.appColors.onSuccessContainer
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (reveal.couponCode != null) {
                    Button(onClick = { onUseCoupon(reveal.couponCode) }) { Text("Apply") }
                    OutlinedButton(
                        onClick = {
                            clipboard?.setPrimaryClip(
                                ClipData.newPlainText("Reward coupon", reveal.couponCode)
                            )
                            copied = true
                        }
                    ) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (copied) "Copied" else "Copy code")
                    }
                }
                TextButton(onClick = onDismiss) { Text("Dismiss") }
            }
        }
    }
}

@Composable
private fun LoadingRow(message: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

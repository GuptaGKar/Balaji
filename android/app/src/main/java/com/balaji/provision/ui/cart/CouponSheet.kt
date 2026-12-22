package com.balaji.provision.ui.cart

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.balaji.provision.ui.components.OutlinedTextField
import androidx.compose.material3.Surface
import com.balaji.provision.ui.components.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.AvailableCoupon
import com.balaji.provision.domain.model.formatRupees
import com.balaji.provision.ui.components.liquidGlass
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.orders.formatOrderTimestamp
import com.balaji.provision.ui.profile.ReferralCodeEntry
import com.balaji.provision.ui.profile.ReferralFeedback
import com.balaji.provision.ui.profile.ScratchCardsSection
import com.balaji.provision.ui.rewards.RewardsUiState
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.appColors
import com.balaji.provision.ui.i18n.LocalizedText as Text

/** Line under "Apply Coupon": how many can be used now, or how many exist at all. */
fun couponRowHint(coupons: List<AvailableCoupon>): String? {
    val usable = coupons.count { it.eligible }
    return when {
        usable == 1 -> "1 coupon you can use now"
        usable > 1 -> "$usable coupons you can use now"
        coupons.size == 1 -> "1 coupon available"
        coupons.isNotEmpty() -> "${coupons.size} coupons available"
        else -> null
    }
}

/** The basket's coupon row. Tapping it opens [CouponSheet]; an applied coupon shows its worth. */
@Composable
fun CouponRow(
    appliedCode: String?,
    couponApplied: Boolean,
    couponError: String?,
    availableCoupons: AvailableCouponsUiState,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    val applied = couponApplied && !appliedCode.isNullOrBlank()
    val detail = if (applied) {
        availableCoupons.coupons
            .firstOrNull { it.code.equals(appliedCode, ignoreCase = true) }
            ?.savingLabel
    } else {
        couponRowHint(availableCoupons.coupons)
    }
    val accent = if (applied) {
        MaterialTheme.appColors.success
    } else {
        MaterialTheme.appColors.accentText
    }
    Surface(
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                fill = MaterialTheme.colorScheme.surface
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    enabled = !applied,
                    role = Role.Button,
                    onClickLabel = tr("See coupons"),
                    onClick = onOpen
                )
                .heightIn(min = 60.dp)
                .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                Icons.Default.LocalOffer,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (applied) "Coupon $appliedCode applied" else "Apply Coupon",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (applied) accent else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!detail.isNullOrBlank()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    )
                }
                // The server can drop a coupon after a quantity change; the reason must show here.
                if (!applied && !couponError.isNullOrBlank()) {
                    Text(
                        text = couponError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            if (applied) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(BalajiDesign.MinTouchTarget)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = tr("Remove coupon $appliedCode"),
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                Icon(
                    Icons.Default.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

/**
 * The card "Apply Coupon" opens: a code field, every coupon this customer has, and their scratch
 * cards. The whole coupon or opened scratch card is the button that applies it. The basket closes
 * this sheet when the server confirms the coupon; a refusal stays here with its reason.
 */
@Composable
fun CouponSheet(
    couponInput: String,
    couponError: String?,
    availableCoupons: AvailableCouponsUiState,
    scratchState: RewardsUiState,
    onInputChange: (String) -> Unit,
    onApplyInput: () -> Unit,
    onApplyCode: (String) -> Unit,
    onRetryCoupons: () -> Unit,
    onScratch: (String) -> Unit,
    onScratchRetry: () -> Unit,
    onDismissRevealed: () -> Unit,
    onClearScratchFeedback: () -> Unit,
    onReferralInputChange: (String) -> Unit,
    onSubmitReferral: () -> Unit,
    onDismiss: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val scroll = rememberScrollState()
    // The reason sits under the code field, which may be scrolled away from the tapped coupon.
    LaunchedEffect(couponError) {
        if (!couponError.isNullOrBlank()) scroll.animateScrollTo(0)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .imePadding()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Apply Coupon",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = couponInput,
                    onValueChange = onInputChange,
                    placeholder = { Text("Enter code") },
                    singleLine = true,
                    isError = !couponError.isNullOrBlank(),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(BalajiDesign.RadiusControl),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            onApplyInput()
                        }
                    )
                )
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        onApplyInput()
                    },
                    enabled = couponInput.isNotBlank(),
                    shape = RoundedCornerShape(BalajiDesign.RadiusControl),
                    modifier = Modifier.height(56.dp)
                ) {
                    Text("Apply")
                }
            }
            if (!couponError.isNullOrBlank()) {
                Text(
                    text = couponError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Text(
                text = "Available coupons",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 4.dp)
            )
            when {
                !availableCoupons.error.isNullOrBlank() -> {
                    Text(
                        availableCoupons.error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    TextButton(onClick = onRetryCoupons) { Text("Retry coupons") }
                }
                // A refresh keeps the current cards; only the very first load shows a spinner.
                !availableCoupons.hasLoaded -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        "Loading available coupons…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                availableCoupons.coupons.isEmpty() -> Text(
                    "No coupons available right now.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> availableCoupons.coupons
                    .sortedByDescending { it.eligible }
                    .forEach { coupon -> CouponOption(coupon) { onApplyCode(coupon.code) } }
            }

            // A new customer looks for a place to type a friend's code here, not on Profile.
            if (scratchState.referral?.canEnterCode == true) {
                ReferralCodeEntry(scratchState, onReferralInputChange, onSubmitReferral)
            } else {
                ReferralFeedback(scratchState)
            }

            // Nothing is said about scratch cards while the store has them switched off.
            if (scratchState.scratch?.enabled == true) {
                ScratchCardsSection(
                    state = scratchState,
                    onScratch = onScratch,
                    onRetry = onScratchRetry,
                    onDismissRevealed = onDismissRevealed,
                    onClearFeedback = onClearScratchFeedback,
                    onUseCoupon = onApplyCode,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

/** One coupon. The whole card applies it; one that does not fit explains why and stays inert. */
@Composable
private fun CouponOption(coupon: AvailableCoupon, onApply: () -> Unit) {
    val usable = coupon.eligible
    Surface(
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (usable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .clickable(
                    enabled = usable,
                    role = Role.Button,
                    onClickLabel = tr("Apply"),
                    onClick = onApply
                )
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = coupon.savingLabel.ifBlank { coupon.code },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = coupon.code,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (coupon.description.isNotBlank() && coupon.description != coupon.savingLabel) {
                    Text(
                        text = coupon.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (coupon.minOrderPaise > 0L) {
                    Text(
                        text = "For baskets of ${formatRupees(coupon.minOrderPaise)} or more",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                formatOrderTimestamp(coupon.expiresAt, "d MMM yyyy")?.let { expiry ->
                    Text(
                        text = "Expires $expiry",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!usable) {
                    Text(
                        text = coupon.reason?.takeIf { it.isNotBlank() }
                            ?: "Not eligible for this basket",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            if (usable) {
                // A label, not a second button: the card around it is the control.
                Text(
                    text = "Tap to apply",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.appColors.accentText
                )
            }
        }
    }
}

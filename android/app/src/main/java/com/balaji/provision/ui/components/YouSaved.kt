package com.balaji.provision.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.formatRupees
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.appColors
import com.balaji.provision.ui.i18n.LocalizedText as Text

/**
 * "You saved ₹X" under a total. [savedPaise] always comes from the server: the MRP saving on every
 * line plus the coupon discount. It is information, not a line that is subtracted again.
 */
@Composable
fun YouSaved(savedPaise: Long, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(BalajiDesign.RadiusControl),
        color = MaterialTheme.appColors.successContainer
    ) {
        Text(
            text = "You saved ${formatRupees(savedPaise)}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.appColors.onSuccessContainer,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }
}

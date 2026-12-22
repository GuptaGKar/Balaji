package com.balaji.provision.ui.manager

import com.balaji.provision.ui.theme.BalajiDesign
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import androidx.compose.material3.Text
import com.balaji.provision.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.balaji.provision.ui.theme.appColors

/**
 * Dispatch and delivery proof. Photos and videos both count; the transition itself is
 * blocked by the database until the matching proof exists.
 */
@Composable
internal fun ProofSection(
    proofs: Map<String, String>,
    uploadingStage: String?,
    openingStage: String?,
    onView: (String) -> Unit,
    onUpload: (String) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        shape = RoundedCornerShape(BalajiDesign.RadiusControl)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Dispatch & delivery proof", fontWeight = FontWeight.SemiBold)
            ProofRow(
                label = "Dispatch",
                detail = proofs["dispatch"]?.let { "Uploaded - tap View to open" }
                    ?: "Required before Out for delivery",
                present = proofs.containsKey("dispatch"),
                busy = uploadingStage == "dispatch" || openingStage == "dispatch",
                onUpload = { onUpload("dispatch") },
                onView = { onView("dispatch") }
            )
            ProofRow(
                label = "Delivery",
                detail = proofs["delivery"]?.let { "Uploaded - tap View to open" }
                    ?: "Required before Delivered",
                present = proofs.containsKey("delivery"),
                busy = uploadingStage == "delivery" || openingStage == "delivery",
                onUpload = { onUpload("delivery") },
                onView = { onView("delivery") }
            )
        }
    }
}

@Composable
private fun ProofRow(
    label: String,
    detail: String,
    present: Boolean,
    busy: Boolean,
    onUpload: () -> Unit,
    onView: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Medium)
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (present) MaterialTheme.appColors.accentText
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (busy) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (present) {
                    TextButton(onClick = onView) { Text("View") }
                }
                OutlinedButton(onClick = onUpload) {
                    Text(if (present) "Replace" else "Upload")
                }
            }
        }
    }
}

internal fun openProofPreview(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (missingViewer: ActivityNotFoundException) {
        Toast.makeText(context, "No app is available to view this proof.", Toast.LENGTH_LONG).show()
    } catch (denied: SecurityException) {
        Toast.makeText(context, "Your device could not open this proof.", Toast.LENGTH_LONG).show()
    }
}

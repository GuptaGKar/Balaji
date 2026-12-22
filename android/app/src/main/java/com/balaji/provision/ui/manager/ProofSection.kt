package com.balaji.provision.ui.manager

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.i18n.LocalizedText as Text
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
    neededStage: String?,
    uploadingStage: String?,
    openingStage: String?,
    onView: (String) -> Unit,
    onUpload: (String) -> Unit
) {
    // Only the photo that is needed now or already there; the other one is not this step's business.
    val stages = listOf("dispatch", "delivery").filter { it in proofs || it == neededStage }
    if (stages.isEmpty()) return
    StaffCard {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Order photos", fontWeight = FontWeight.Bold)
            stages.forEach { stage ->
                val present = stage in proofs
                ProofRow(
                    label = if (stage == "dispatch") "Packed order" else "At delivery",
                    detail = if (present) "Added" else "Needed for the next step",
                    present = present,
                    busy = uploadingStage == stage || openingStage == stage,
                    onUpload = { onUpload(stage) },
                    onView = { onView(stage) }
                )
            }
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
                    Text(if (present) "Replace" else "Add")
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

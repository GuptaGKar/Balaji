package com.balaji.provision.ui.manager

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.balaji.provision.BuildConfig
import com.balaji.provision.ui.components.navPillReserve
import com.balaji.provision.ui.i18n.AppLanguage
import com.balaji.provision.ui.i18n.LocalizedText as Text

/** How the app looks and reads. The same choices as on the customer's Profile. */
class AppLook(
    val dark: Boolean,
    val onDark: (Boolean) -> Unit,
    val language: AppLanguage,
    val onLanguage: (AppLanguage) -> Unit
)

/** Everything that is not needed every hour. */
@Composable
internal fun MoreTab(
    isManager: Boolean,
    look: AppLook,
    onRequests: () -> Unit,
    onAnnounce: () -> Unit,
    onLabels: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val dashboard = BuildConfig.STAFF_WEB_URL.trim().trimEnd('/')
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = navPillReserve() + 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { AnnounceRow(onAnnounce) }
        item { MoreRow(Icons.Default.AddComment, "Customer requests", "Items customers asked you to stock", onRequests) }
        item { MoreRow(Icons.Default.QrCode2, "Barcode labels", "Print labels on a Bluetooth printer", onLabels) }
        if (dashboard.isNotBlank()) {
            item {
                MoreRow(Icons.Default.Language, "Web dashboard", "Catalogue, reports and settings") {
                    openInBrowser(context, dashboard)
                }
            }
            if (isManager) item {
                MoreRow(Icons.Default.PersonAdd, "Add staff or rider", "Opens the web dashboard") {
                    openInBrowser(context, "$dashboard/staff")
                }
            }
        }
        item { LookCard(look) }
        item { MoreRow(Icons.Default.Logout, "Sign out", null, onSignOut) }
    }
}

/** Language and dark mode, shared by the staff and the rider pages. */
@Composable
internal fun LookCard(look: AppLook) {
    StaffCard {
        Column(Modifier.padding(vertical = 6.dp)) {
            Row(
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(Icons.Default.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Language", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            ChoiceRow(
                options = AppLanguage.entries.map { it to it.nativeLabel },
                selected = look.language,
                onSelect = look.onLanguage
            )
            Row(
                modifier = Modifier
                    .toggleable(value = look.dark, role = Role.Switch, onValueChange = look.onDark)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(Icons.Default.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    "Dark mode",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = look.dark, onCheckedChange = null)
            }
        }
    }
}

/** Managers and store staff may write to customers; the server checks it again. */
@Composable
internal fun AnnounceRow(onClick: () -> Unit) =
    MoreRow(Icons.Default.Campaign, "Send a notification", "Write a message to all customers", onClick)

@Composable
private fun MoreRow(icon: ImageVector, title: String, detail: String?, onClick: () -> Unit) {
    StaffCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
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

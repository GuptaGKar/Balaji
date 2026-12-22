package com.balaji.provision.ui.profile

import kotlinx.coroutines.Dispatchers
import androidx.compose.material3.IconButton
import com.balaji.provision.ui.theme.BalajiDesign
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.components.OutlinedTextField
import androidx.compose.material3.Switch
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import com.balaji.provision.BuildConfig
import com.balaji.provision.domain.model.SavedAddress
import com.balaji.provision.ui.account.AccountViewModel
import com.balaji.provision.ui.account.AddressEditorDialog
import com.balaji.provision.ui.account.SavedAddressCard
import com.balaji.provision.ui.components.StoreTopBar
import com.balaji.provision.ui.components.liquidGlass
import com.balaji.provision.ui.components.rememberReduceMotion
import com.balaji.provision.ui.coachmarks.CoachMarksViewModel
import com.balaji.provision.ui.coachmarks.coachMarkTarget
import com.balaji.provision.ui.auth.AuthViewModel
import com.balaji.provision.ui.home.HomeViewModel
import com.balaji.provision.ui.i18n.AppLanguage
import com.balaji.provision.ui.i18n.LocalAppStrings
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.rewards.RewardsViewModel
import com.balaji.provision.ui.theme.captureThemeTransitionOrigin
import com.balaji.provision.ui.theme.rememberThemeTransitionController
import com.balaji.provision.ui.theme.appColors

@Composable
fun ProfileScreen(
    onBack: () -> Unit = {},
    isDarkTheme: Boolean = false,
    onToggleTheme: (Boolean) -> Unit = {},
    language: AppLanguage = AppLanguage.ENGLISH,
    onLanguageChange: (AppLanguage) -> Unit = {},
    onNavigateToSignIn: () -> Unit = {},
    onOpenPrivacy: () -> Unit = {},
    onOpenTerms: () -> Unit = {},
    onOpenAccountDeletion: () -> Unit = {},
    onOpenRequests: () -> Unit = {},
    onOpenFavourites: () -> Unit = {},
    homeViewModel: HomeViewModel = hiltViewModel(),
    authViewModel: AuthViewModel = hiltViewModel(),
    coachMarksViewModel: CoachMarksViewModel = hiltViewModel(),
    // Supplied by the shell so the profile, cart, checkout and the first-run gate read one copy
    // of the profile and address list.
    accountViewModel: AccountViewModel,
    rewardsViewModel: RewardsViewModel = hiltViewModel()
) {
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val state by homeViewModel.state.collectAsState()
    val authState by authViewModel.state.collectAsState()
    val accountState by accountViewModel.state.collectAsState()
    // Immediate: the referral box reads its text back, and a frame of delay drops letters typed fast.
    val rewardsState by rewardsViewModel.state.collectAsState(Dispatchers.Main.immediate)
    val session = authState.session
    val storePhone = state.contactPhone?.filter { it.isDigit() || it == '+' }?.takeIf { it.isNotBlank() }
    val displayName = accountState.profile?.displayName?.takeIf { it.isNotBlank() }
        ?: session?.email
        ?: "Customer"
    val verifiedPhone = accountState.profile?.phone?.takeIf { it.isNotBlank() } ?: session?.phone

    var showEditProfile by remember { mutableStateOf(false) }
    var showAddressEditor by remember { mutableStateOf(false) }
    var editingAddress by remember { mutableStateOf<SavedAddress?>(null) }
    var deletingAddress by remember { mutableStateOf<SavedAddress?>(null) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var showDeleteAccount by remember { mutableStateOf(false) }
    var deleteConfirmation by remember { mutableStateOf("") }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var profileDialogError by remember { mutableStateOf<String?>(null) }
    var addressDialogError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (session != null) accountViewModel.refresh()
    }

    LaunchedEffect(session?.userId) {
        if (session?.userId != null) {
            // Referral only: the scratch-card block moved to the basket coupon panel
            // (2026-12-19), so Profile no longer needs to fetch scratch state on open.
            rewardsViewModel.loadReferral()
        } else {
            rewardsViewModel.reset()
        }
    }

    val dialStorePhone = {
        if (storePhone != null) {
            val intent = Intent(Intent.ACTION_DIAL, "tel:$storePhone".toUri())
            context.startActivity(intent)
        }
    }

    // Testers' feedback, item 3: a "Rate Your App" entry in settings that opens the
    // store listing. Try the market: scheme first (it opens the Play Store app);
    // sideloaded pilot installs have no Play Store, so fall back to the browser
    // listing. Deliberately try/catch rather than resolveActivity(): package
    // visibility on Android 11+ hides the Play Store from queries even though
    // startActivity() would still succeed.
    val openPlayStore = {
        val market = Intent(
            Intent.ACTION_VIEW,
            AppPromotion.marketUri(BuildConfig.APPLICATION_ID).toUri()
        )
        val web = Intent(
            Intent.ACTION_VIEW,
            AppPromotion.webUrl(BuildConfig.APPLICATION_ID).toUri()
        )
        try {
            context.startActivity(market)
        } catch (e: android.content.ActivityNotFoundException) {
            try {
                context.startActivity(web)
            } catch (e2: android.content.ActivityNotFoundException) {
                // No Play Store and no browser handler: nothing to open, and the row
                // is not worth crashing the settings screen over.
            }
        }
    }

    // Testers' feedback, item 4: a "Share App" entry that sends the store link through
    // any installed app. The message is pre-written and stays editable in the sheet.
    // The copy and chooser title are resolved here (composition scope) because the
    // share lambda itself is not composable.
    val shareMessage = LocalAppStrings.current.format(
        AppPromotion.SHARE_TEMPLATE,
        AppPromotion.webUrl(BuildConfig.APPLICATION_ID)
    )
    val shareChooserTitle = tr("Share this app")
    val shareApp = {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareMessage)
        }
        context.startActivity(
            Intent.createChooser(send, shareChooserTitle)
        )
    }

    if (showEditProfile) {
        EditProfileDialog(
            initialName = accountState.profile?.displayName.orEmpty(),
            phone = verifiedPhone,
            isSaving = accountState.isSaving,
            error = profileDialogError,
            onDismiss = {
                if (!accountState.isSaving) {
                    showEditProfile = false
                    profileDialogError = null
                }
            },
            onSave = { name ->
                accountViewModel.updateDisplayName(name) { success, message ->
                    if (success) {
                        showEditProfile = false
                        profileDialogError = null
                    } else {
                        profileDialogError = message
                    }
                }
            }
        )
    }

    if (showAddressEditor) {
        AddressEditorDialog(
            initial = editingAddress,
            defaultName = displayName.takeIf { it != "Customer" },
            defaultPhone = verifiedPhone,
            isSaving = accountState.isSaving,
            serverError = addressDialogError,
            onDismiss = {
                if (!accountState.isSaving) {
                    showAddressEditor = false
                    editingAddress = null
                    addressDialogError = null
                }
            },
            onSave = { draft ->
                accountViewModel.saveAddress(draft, editingAddress?.id) { success, _, message ->
                    if (success) {
                        showAddressEditor = false
                        editingAddress = null
                        addressDialogError = null
                    } else {
                        addressDialogError = message
                    }
                }
            }
        )
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { Text("Sign out?") },
            text = { Text("You can sign in again anytime. Your saved addresses stay with your account.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutConfirm = false
                        authViewModel.signOut()
                    }
                ) {
                    Text("Sign out", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showDeleteAccount) {
        AlertDialog(
            onDismissRequest = {
                if (!accountState.isDeleting) {
                    showDeleteAccount = false
                    deleteConfirmation = ""
                    deleteError = null
                }
            },
            title = { Text("Delete your account?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Your saved addresses, phone number, name and notifications will be removed. " +
                            "Completed order and bill amounts are retained for accounting in an anonymised form."
                    )
                    Text(
                        "Active orders must be completed or cancelled first."
                    )
                    OutlinedTextField(
                        value = deleteConfirmation,
                        onValueChange = {
                            deleteConfirmation = it
                            deleteError = null
                        },
                        label = { Text("Type DELETE to confirm") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(BalajiDesign.RadiusCard)
                    )
                    if (deleteError != null) {
                        Text(
                            deleteError.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !accountState.isDeleting &&
                        deleteConfirmation.trim().equals("DELETE", ignoreCase = true),
                    onClick = {
                        accountViewModel.deleteAccount(deleteConfirmation) { success, message ->
                            if (success) {
                                showDeleteAccount = false
                                deleteConfirmation = ""
                                authViewModel.signOut()
                            } else {
                                deleteError = message
                            }
                        }
                    }
                ) {
                    Text(
                        if (accountState.isDeleting) "Deleting..." else "Delete account",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !accountState.isDeleting,
                    onClick = {
                        showDeleteAccount = false
                        deleteConfirmation = ""
                        deleteError = null
                    }
                ) {
                    Text("Keep account")
                }
            }
        )
    }

    deletingAddress?.let { address ->
        AlertDialog(
            onDismissRequest = { if (!accountState.isSaving) deletingAddress = null },
            title = { Text("Delete address?") },
            text = { Text("${address.label.ifBlank { "This address" }} will be removed from your saved addresses.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        accountViewModel.deleteAddress(address.id)
                        deletingAddress = null
                    },
                    enabled = !accountState.isSaving
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingAddress = null }, enabled = !accountState.isSaving) {
                    Text("Cancel")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
    ) {
        StoreTopBar(
            title = "Profile & account",
            subtitle = if (session != null) "Your details and saved addresses" else "Sign in to manage your account",
            leadingIcon = Icons.Default.Person,
            onBack = onBack
        )

        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .coachMarkTarget("profile-account")
                    .liquidGlass(
                        shape = RoundedCornerShape(BalajiDesign.RadiusHero),
                        fill = MaterialTheme.colorScheme.primaryContainer
                    ),
                shape = RoundedCornerShape(BalajiDesign.RadiusHero),
                colors = CardDefaults.cardColors(
                    containerColor = Color.Transparent
                )
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            displayName,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            verifiedPhone ?: "Not signed in",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                        Text(
                            if (session != null) "Customer account" else "Sign in to place orders and view order history.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                        )
                    }

                    if (session != null) {
                        // An icon, not a labelled button: the label pushed the phone number
                        // onto a second line on a 360 dp screen.
                        IconButton(onClick = { showEditProfile = true }) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = tr("Edit"),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            if (session == null) {
                Button(
                    onClick = onNavigateToSignIn,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Sign In / Create Account")
                }
            }

            // Near the top (owner, 2026-12-22): under the saved addresses nobody saw it.
            ReferralCard(
                state = rewardsState,
                onInputChange = rewardsViewModel::onReferralInputChange,
                onSubmit = rewardsViewModel::submitReferralCode,
                onRetry = rewardsViewModel::loadReferral
            )

            var switchBounds by remember { mutableStateOf<Rect?>(null) }
            val transitionController = rememberThemeTransitionController()
            val reduceMotion = rememberReduceMotion()
            // The reveal covers the screen with the exact background it is showing before the
            // flip, so the overlay must not grab a library default - this is the app's own
            // colour scheme. Captured in composition, where it updates with the theme.
            val currentBackground = MaterialTheme.colorScheme.background

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(
                        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                        fill = MaterialTheme.colorScheme.surface
                    ),
                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                // Elevation 0: the fill is transparent glass, and a shadow under it renders as a grey
                // outline on device - the profile cards looked boxed rather than lifted.
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        if (isDarkTheme) Icons.Default.DarkMode else Icons.Default.LightMode,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            "Dark mode",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (isDarkTheme) "On · dark colours" else "Off · light colours",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isDarkTheme,
                        // The reveal starts at the switch itself, which is where the eye is
                        // when the theme changes.
                        modifier = Modifier.captureThemeTransitionOrigin { bounds ->
                            switchBounds = bounds
                        },
                        onCheckedChange = { newValue ->
                            // Stage 1 of the ink-spread: the old background covers Profile and
                            // a hole opens onto the new theme from the switch itself. The
                            // theme flips in the same frame, hidden behind the overlay (see
                            // ThemeTransition). Outside a transition host, or under reduced
                            // motion, the change simply applies.
                            if (transitionController != null && !reduceMotion) {
                                val origin = switchBounds?.center
                                    ?: androidx.compose.ui.geometry.Offset(0f, 0f)
                                transitionController.trigger(
                                    origin = origin,
                                    coverColor = currentBackground
                                ) {
                                    onToggleTheme(newValue)
                                }
                            } else {
                                onToggleTheme(newValue)
                            }
                        }
                    )
                }
            }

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
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Default.Translate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Language",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "App labels and messages",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppLanguage.entries.forEach { option ->
                            FilterChip(
                                selected = language == option,
                                onClick = { onLanguageChange(option) },
                                label = { Text(option.nativeLabel) }
                            )
                        }
                    }
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(
                        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                        fill = MaterialTheme.colorScheme.surface
                    ),
                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                // Elevation 0: the fill is transparent glass, and a shadow under it renders as a grey
                // outline on device - the profile cards looked boxed rather than lifted.
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Saved addresses",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (session != null) {
                            TextButton(
                                onClick = {
                                    editingAddress = null
                                    addressDialogError = null
                                    showAddressEditor = true
                                },
                                enabled = !accountState.isSaving
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(" Add")
                            }
                        }
                    }
                    Divider(color = MaterialTheme.colorScheme.outlineVariant)

                    if (session != null) {
                        if (accountState.isLoading && accountState.addresses.isEmpty()) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        } else if (accountState.addresses.isEmpty()) {
                            Text(
                                "No saved addresses yet. Add one so checkout is faster.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(
                                onClick = {
                                    editingAddress = null
                                    addressDialogError = null
                                    showAddressEditor = true
                                },
                                enabled = !accountState.isSaving
                            ) {
                                Text("Add delivery address")
                            }
                        } else {
                            accountState.addresses.forEach { address ->
                                SavedAddressCard(
                                    address = address,
                                    isBusy = accountState.isSaving,
                                    onEdit = {
                                        editingAddress = address
                                        addressDialogError = null
                                        showAddressEditor = true
                                    },
                                    onDelete = { deletingAddress = address },
                                    onSetDefault = { accountViewModel.setDefaultAddress(address.id) }
                                )
                            }
                        }

                        if (accountState.error != null) {
                            Text(
                                accountState.error.orEmpty(),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                            TextButton(onClick = { accountViewModel.refresh() }) {
                                Text("Retry")
                            }
                        }
                    } else {
                        Text(
                            "Sign in to save addresses for faster checkout.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(
                        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                        fill = MaterialTheme.colorScheme.surface
                    ),
                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                colors = CardDefaults.cardColors(
                    containerColor = Color.Transparent
                ),
                // Elevation 0: the fill is transparent glass, and a shadow under it renders as a grey
                // outline on device - the profile cards looked boxed rather than lifted.
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "Privacy & account",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Divider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    InfoRow("How to use", "Replay", onClick = { coachMarksViewModel.rearmAll() })
                    InfoRow("Privacy policy", "Open", onClick = onOpenPrivacy)
                    InfoRow("Terms of use", "Open", onClick = onOpenTerms)
                    InfoRow("Account deletion help", "Open", onClick = onOpenAccountDeletion)
                    InfoRow("Request an item", "Open", onClick = onOpenRequests)
                    InfoRow("Favourites", "Open", onClick = onOpenFavourites)
                    if (session != null) {
                        TextButton(
                            onClick = {
                                deleteError = null
                                deleteConfirmation = ""
                                showDeleteAccount = true
                            },
                            enabled = !accountState.isDeleting,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                Icons.Default.DeleteForever,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Delete my account", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            if (session != null) {
                OutlinedButton(
                    onClick = { showSignOutConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Sign out", style = MaterialTheme.typography.labelLarge)
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(
                        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                        fill = MaterialTheme.colorScheme.surface
                    ),
                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                colors = CardDefaults.cardColors(
                    containerColor = Color.Transparent
                ),
                // Elevation 0: the fill is transparent glass, and a shadow under it renders as a grey
                // outline on device - the profile cards looked boxed rather than lifted.
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Store, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            "Balaji Provision Store",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Divider(modifier = Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    InfoRow("Application Version", BuildConfig.VERSION_NAME)
                    InfoRow("Fulfillment Mode", "Hyperlocal Local Delivery")
                    if (storePhone != null) {
                        InfoRow("Support Phone", storePhone, onClick = dialStorePhone)
                    }
                    // Testers' feedback, items 3 and 4: rate and share from settings.
                    InfoRow("Rate this app", "Open", onClick = openPlayStore)
                    InfoRow("Share this app", "Open", onClick = shareApp)
                }
            }
        }
    }
}

@Composable
private fun EditProfileDialog(
    initialName: String,
    phone: String?,
    isSaving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Edit details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Your name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(BalajiDesign.RadiusCard)
                )
                Text(
                    "Mobile: ${phone ?: "Not available"}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "Your mobile number is verified and used to sign in. Change the contact number on an address instead.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                val message = localError ?: error
                if (message != null) {
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (name.isBlank()) {
                        localError = "Enter your name."
                    } else {
                        localError = null
                        onSave(name)
                    }
                },
                enabled = !isSaving
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun InfoRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            value,
            modifier = Modifier.weight(1.3f),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            color = if (onClick != null) MaterialTheme.appColors.accentText else MaterialTheme.colorScheme.onSurface
        )
    }
}

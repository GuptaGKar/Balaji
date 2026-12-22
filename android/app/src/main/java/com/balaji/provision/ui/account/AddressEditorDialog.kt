package com.balaji.provision.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.components.OutlinedTextField
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.balaji.provision.data.location.AreaSuggestion
import com.balaji.provision.data.location.GeoPoint
import com.balaji.provision.data.location.chipLabel
import com.balaji.provision.data.location.patchOnto
import com.balaji.provision.domain.model.AddressDraft
import com.balaji.provision.domain.model.SavedAddress
import com.balaji.provision.domain.model.withSavedLocation
import java.util.Locale
import android.Manifest
import android.content.pm.PackageManager
import com.balaji.provision.ui.theme.appColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddressEditorDialog(
    initial: SavedAddress?,
    defaultName: String?,
    defaultPhone: String?,
    isSaving: Boolean,
    serverError: String?,
    onDismiss: () -> Unit,
    onSave: (AddressDraft) -> Unit,
    /**
     * Values fetched before the form opened - the first-run location fix fills the street, area,
     * city, state and PIN so the customer edits a real address instead of retyping it.
     */
    prefill: AddressDraft? = null,
    /** Open with the delivery map already showing, centred on [prefill]'s point. */
    startWithMap: Boolean = false,
    /**
     * True when [prefill] was built from a fix this device obtained moments ago (the first-run
     * flow). Existing saved addresses and hand-typed drafts must not claim that.
     */
    prefillIsLive: Boolean = false,
    locationViewModel: AddressLocationViewModel = hiltViewModel(),
    mapPickerViewModel: AddressMapPickerViewModel = hiltViewModel(),
    suggestionViewModel: AreaSuggestionViewModel = hiltViewModel()
) {
    val startingDraft = remember(initial?.id, prefill) {
        initial?.toDraft() ?: prefill ?: AddressDraft(
            recipientName = defaultName.orEmpty(),
            phone = defaultPhone.orEmpty()
        )
    }
    var label by remember(startingDraft) { mutableStateOf(startingDraft.label) }
    var recipientName by remember(startingDraft) { mutableStateOf(startingDraft.recipientName) }
    var phone by remember(startingDraft) { mutableStateOf(startingDraft.phone) }
    var addressLines by remember(startingDraft) { mutableStateOf(startingDraft.addressLines) }
    var landmark by remember(startingDraft) { mutableStateOf(startingDraft.landmark) }
    var area by remember(startingDraft) { mutableStateOf(startingDraft.area) }
    var city by remember(startingDraft) { mutableStateOf(startingDraft.city) }
    var state by remember(startingDraft) { mutableStateOf(startingDraft.state) }
    var postalCode by remember(startingDraft) { mutableStateOf(startingDraft.postalCode) }
    var isDefault by remember(startingDraft) { mutableStateOf(startingDraft.isDefault) }
    // Owner decisions 2026-12-08 and 2026-12-10: a live device fix is compulsory when saving
    // an address, and it is set only by a device fix in this session - never by an area
    // suggestion or an existing saved pin. The first-run flow is the one exception: its
    // prefill was captured from the device moments before the dialog opened, so the caller
    // marks it live. A map drag may refine the point (see adjustedPoint), but it can only
    // refine a fix that already exists.
    var liveFix by remember(startingDraft, prefillIsLive) {
        mutableStateOf(
            if (prefillIsLive) {
                startingDraft.lat?.let { value ->
                    startingDraft.lng?.let { other -> GeoPoint(value, other) }
                }
            } else {
                null
            }
        )
    }
    var localError by remember { mutableStateOf<String?>(null) }
    // Owner decision 2026-12-10: dragging the map is an optional refinement of the live fix,
    // not a replacement for it. Null until the customer actually moves the map, so saving
    // without ever touching the map stores the fix itself.
    var adjustedPoint by remember(startingDraft, prefillIsLive) {
        mutableStateOf<GeoPoint?>(null)
    }
    // First-run flow opens straight onto the map: the fix is already known and showing the pin
    // is the quickest way to confirm "this is my building" before saving.
    var showMapPicker by remember { mutableStateOf(startWithMap && liveFix != null) }

    val locationState by locationViewModel.state.collectAsState()
    val suggestionState by suggestionViewModel.state.collectAsState()

    /**
     * Folds a tapped completion into the form. The decisions about what a completion may and may
     * not overwrite live in `patchOnto`, which is unit-tested; this only moves values between the
     * field state and that rule, so the two cannot drift apart.
     */
    fun applySuggestion(item: AreaSuggestion) {
        val patched = item.patchOnto(
            AddressDraft(
                label = label,
                recipientName = recipientName,
                phone = phone,
                addressLines = addressLines,
                landmark = landmark,
                area = area,
                city = city,
                state = state,
                postalCode = postalCode,
                isDefault = isDefault
            )
        )
        recipientName = patched.recipientName
        phone = patched.phone
        addressLines = patched.addressLines
        landmark = patched.landmark
        area = patched.area
        city = patched.city
        state = patched.state
        postalCode = patched.postalCode
        // The point is deliberately not taken from a completion: saved coordinates have to
        // start from a live device fix, which an area chip cannot provide. A map drag may
        // refine that fix later, but a suggestion never sets coordinates.
    }
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) {
            // One fix feeds the form, the save gate and (when open) the map. The map starts
            // from this fix and may only refine it; it never invents a starting point.
            locationViewModel.useCurrentLocation()
        } else {
            locationViewModel.onPermissionDenied()
        }
    }

    LaunchedEffect(initial?.id) {
        locationViewModel.reset()
        mapPickerViewModel.reset()
        // Re-apply the caller's choice: this effect runs after the first composition and would
        // otherwise close a map the first-run flow asked to open. An address that needs a new
        // live fix has no map to open yet.
        showMapPicker = startWithMap && liveFix != null
    }

    // Keyed on the request id, not the coordinates: fetching from the same spot returns an
    // equal GeoPoint, and the customer may have pressed the button again on purpose.
    LaunchedEffect(locationState.requestId) {
        if (locationState.requestId == 0) return@LaunchedEffect
        val fix = locationState.fix ?: return@LaunchedEffect
        liveFix = fix
        // A fresh fix supersedes any point the customer had dragged to; the map is about to
        // move onto the new fix anyway, which will re-report it as the current point.
        adjustedPoint = null
        localError = null
        val place = locationState.place
        if (place != null) {
            if (addressLines.isBlank()) addressLines = place.addressLine.orEmpty()
            if (area.isBlank()) area = place.area.orEmpty()
            if (city.isBlank()) city = place.city.orEmpty()
            if (state.isBlank()) state = place.state.orEmpty()
            if (postalCode.isBlank()) postalCode = place.postalCode.orEmpty()
        }
        // A fix that arrives while the map is open has to move the camera, not just the text
        // fields - otherwise "Use my current location" leaves the map somewhere else.
        if (showMapPicker) {
            mapPickerViewModel.openAt(
                point = fix,
                pin = place?.postalCode.orEmpty().ifBlank { postalCode }
            )
        }
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun currentPoint(): GeoPoint? = liveFix

    // Opening the map centres it on the live fix and asks the server about that spot
    // straight away. Dragging afterwards is optional and re-asks about wherever the crosshair
    // is left, so the answer always describes the point that would be saved.
    LaunchedEffect(showMapPicker) {
        if (!showMapPicker) return@LaunchedEffect
        mapPickerViewModel.openAt(point = currentPoint(), pin = postalCode)
    }

    // The PIN in the form is what gates delivery, so editing it must re-ask about the
    // same spot instead of leaving a stale verdict on screen.
    LaunchedEffect(postalCode) {
        if (showMapPicker) mapPickerViewModel.recheck(pin = postalCode)
    }

    fun save() {
        // Text fields first, so a half-filled form is not told to fetch its location.
        val base = AddressDraft(
            label = label,
            recipientName = recipientName,
            phone = phone,
            addressLines = addressLines,
            landmark = landmark,
            area = area,
            city = city,
            state = state,
            postalCode = postalCode,
            isDefault = isDefault
        )
        val textError = base.validateText()
        if (textError != null) {
            localError = textError
            return
        }
        // The live fix is compulsory, so this returns null until "Use my current location"
        // has produced one. A map drag refines the point when the customer made one, but can
        // never stand in for the fix: opening the map alone does not satisfy the gate.
        val draft = base.withSavedLocation(
            liveLat = liveFix?.latitude,
            liveLng = liveFix?.longitude,
            adjustedLat = adjustedPoint?.latitude,
            adjustedLng = adjustedPoint?.longitude
        )
        if (draft == null) {
            localError = "Live location is required. Turn on GPS and tap \"Use my current location\"."
            return
        }
        val pointError = draft.validate()
        if (pointError != null) {
            localError = pointError
            return
        }
        localError = null
        onSave(draft)
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text(
                text = if (initial == null) "Add delivery address" else "Edit delivery address",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (Home, Work)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = recipientName,
                    onValueChange = { recipientName = it },
                    label = { Text("Recipient name *") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Contact mobile number *") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
                OutlinedButton(
                    onClick = {
                        if (hasLocationPermission()) {
                            locationViewModel.useCurrentLocation()
                        } else {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    enabled = !locationState.isLocating,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (locationState.isLocating) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.Default.LocationOn,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (locationState.isLocating) {
                            "Finding your location..."
                        } else {
                            "Use my current location"
                        }
                    )
                }
                if (liveFix == null) {
                    Text(
                        text = "Live location is required to save this address. Turn on GPS and tap \"Use my current location\".",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                // Resolved before the semantics lambda: tr() is composable, the lambda is not.
                val mapToggleLabel = if (showMapPicker) {
                    tr("Hide the delivery area map")
                } else {
                    tr("Show the delivery area around my live location")
                }
                OutlinedButton(
                    onClick = { showMapPicker = !showMapPicker },
                    enabled = liveFix != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = mapToggleLabel
                        }
                ) {
                    Icon(
                        Icons.Default.Map,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (showMapPicker) {
                            "Hide the map"
                        } else {
                            "Show the delivery area around my live location"
                        }
                    )
                }
                if (showMapPicker) {
                    DeliveryMapPicker(
                        viewModel = mapPickerViewModel,
                        onRecenter = {
                            if (hasLocationPermission()) {
                                locationViewModel.useCurrentLocation()
                            } else {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        },
                        livePoint = liveFix,
                        // Optional refinement: dragging records where the crosshair now sits
                        // and re-asks the server about that spot. It never clears the live
                        // fix, so the compulsory "Use my current location" step still holds.
                        onPointSelected = { point ->
                            adjustedPoint = point
                            mapPickerViewModel.pointSelected(point)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                liveFix?.let { fix ->
                    Text(
                        text = "GPS location attached (${String.format(Locale.US, "%.5f", fix.latitude)}, ${String.format(Locale.US, "%.5f", fix.longitude)}). Check the address fields before saving.",
                        color = MaterialTheme.appColors.accentText,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                locationState.error?.let { message ->
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedTextField(
                    value = addressLines,
                    onValueChange = { addressLines = it },
                    label = { Text("Flat / house no. / street *") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2
                )
                OutlinedTextField(
                    value = landmark,
                    onValueChange = { landmark = it },
                    label = { Text("Landmark (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                // ── Completions, from the store's own areas and this customer's own addresses ──
                OutlinedTextField(
                    value = suggestionState.query,
                    onValueChange = { suggestionViewModel.onQueryChange(it) },
                    label = { Text("Search an area or PIN code") },
                    supportingText = {
                        // Honest about the limit of a no-cost, no-tracking autocomplete: it can
                        // only complete what this store already serves.
                        Text("Completes the areas and PIN codes we serve - not street addresses.")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                if (suggestionState.searching) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Text("Searching...", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (suggestionState.suggestions.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        suggestionState.suggestions.forEach { item ->
                            AssistChip(
                                onClick = { applySuggestion(item) },
                                label = { Text(item.chipLabel()) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.LocationOn,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = area,
                        onValueChange = { area = it },
                        label = { Text("Area (optional)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it },
                        label = { Text("City *") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = state,
                        onValueChange = { state = it },
                        label = { Text("State *") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = postalCode,
                        onValueChange = { postalCode = it.filter(Char::isDigit).take(6) },
                        label = { Text("PIN code *") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = isDefault,
                            role = Role.Checkbox,
                            onValueChange = { isDefault = it }
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = isDefault,
                        onCheckedChange = null
                    )
                    Text(
                        text = "Make this my default delivery address",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                val error = localError ?: serverError
                if (error != null) {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = ::save,
                enabled = !isSaving && liveFix != null
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(if (initial == null) "Save address" else "Save changes")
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

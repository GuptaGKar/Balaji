package com.balaji.provision.ui.requests

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.components.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import com.balaji.provision.ui.components.TextButton
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.balaji.provision.data.repository.ProductRequest
import com.balaji.provision.ui.components.liquidGlass
import java.io.File
import java.net.URI
import com.balaji.provision.ui.theme.appColors

/**
 * Customer-facing "ask the store to stock this" screen. A request is not an order:
 * staff either accept it and add the product to the catalogue, or reject it.
 *
 * The photo goes through the system photo picker (no permission needed, no app-level gallery),
 * is validated against the bucket's own limits (JPG/PNG/WebP, 5 MB) before it is ever picked,
 * and is uploaded before the request is created - a failed upload fails the submission with its
 * own message instead of quietly sending a request without the picture.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductRequestsScreen(
    onBack: () -> Unit,
    initialItem: String = "",
    viewModel: ProductRequestsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    var itemName by remember(initialItem) { mutableStateOf(initialItem) }
    var quantity by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var packSize by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var urlError by remember { mutableStateOf<String?>(null) }

    // One picked photo at a time: the file is copied into the app's cache so the upload does
    // not depend on the picker's content URI staying readable.
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var photoFile by remember { mutableStateOf<File?>(null) }
    var photoMime by remember { mutableStateOf<String?>(null) }
    var photoError by remember { mutableStateOf<String?>(null) }

    fun clearForm() {
        itemName = ""
        quantity = ""
        brand = ""
        packSize = ""
        note = ""
        url = ""
        urlError = null
        photoUri = null
        photoFile = null
        photoMime = null
        photoError = null
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        photoError = null
        if (uri == null) return@rememberLauncherForActivityResult
        val mime = context.contentResolver.getType(uri)?.lowercase() ?: ""
        if (mime !in setOf("image/jpeg", "image/png", "image/webp")) {
            photoError = "Choose a JPG, PNG or WebP image."
            return@rememberLauncherForActivityResult
        }
        val extension = when (mime) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        val target = File(context.cacheDir, "request_photo_$extension.tmp")
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: throw java.io.IOException("Could not read the selected photo.")
        }.getOrNull()
        if (copied == null) {
            photoError = "Could not read that photo. Please try another."
            target.delete()
            return@rememberLauncherForActivityResult
        }
        if (target.length() > REQUEST_PHOTO_MAX_BYTES) {
            photoError = "Photo must be ${REQUEST_PHOTO_MAX_BYTES / (1024 * 1024)} MB or smaller."
            target.delete()
            return@rememberLauncherForActivityResult
        }
        photoUri = uri
        photoFile = target
        photoMime = mime
    }

    LaunchedEffect(Unit) { viewModel.load(staffView = false) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Request an item", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = tr("Back"))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "intro") {
                Text(
                    text = "Ask the store to start selling an item it does not stock yet. " +
                        "Once accepted, the store adds it to the catalogue and you can order it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item(key = "form") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(
                            shape = RoundedCornerShape(18.dp),
                            fill = MaterialTheme.colorScheme.surface
                        ),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("New request", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = itemName,
                            onValueChange = { if (it.length <= 120) itemName = it },
                            label = { Text("Item name") },
                            placeholder = { Text("e.g. Jaggery block") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = quantity,
                            onValueChange = { if (it.length <= 40) quantity = it },
                            label = { Text("Quantity (optional)") },
                            placeholder = { Text("e.g. 2 kg") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = brand,
                            onValueChange = { if (it.length <= 60) brand = it },
                            label = { Text("Brand (optional)") },
                            placeholder = { Text("e.g. Aashirvaad") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = packSize,
                            onValueChange = { if (it.length <= 40) packSize = it },
                            label = { Text("Pack size (optional)") },
                            placeholder = { Text("e.g. 1 kg") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = note,
                            onValueChange = { if (it.length <= 500) note = it },
                            label = { Text("Note (optional)") },
                            placeholder = { Text("Brand, size or why you need it") },
                            minLines = 2,
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = url,
                            onValueChange = {
                                if (it.length <= 500) {
                                    url = it
                                    urlError = null
                                }
                            },
                            label = { Text("Product link (optional)") },
                            placeholder = { Text("https://example.com/product") },
                            singleLine = true,
                            isError = urlError != null,
                            supportingText = urlError?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Photo: picked through the system photo picker, previewed, replaceable
                        // and removable before the request is sent.
                        if (photoUri == null) {
                            OutlinedButton(
                                onClick = { photoPicker.launch(
                                    androidx.activity.result.PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly
                                    )
                                ) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Add product photo")
                            }
                        } else {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AsyncImage(
                                        model = photoUri,
                                        contentDescription = tr("Selected product photo"),
                                        modifier = Modifier
                                            .size(56.dp)
                                            .background(
                                                MaterialTheme.colorScheme.surfaceVariant,
                                                RoundedCornerShape(10.dp)
                                            ),
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Photo attached",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            "It will be sent with your request",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(onClick = { photoPicker.launch(
                                        androidx.activity.result.PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    ) }) {
                                        Text("Replace")
                                    }
                                    TextButton(onClick = {
                                        photoUri = null
                                        photoFile = null
                                        photoMime = null
                                        photoError = null
                                    }) {
                                        Text("Remove")
                                    }
                                }
                            }
                        }
                        photoError?.let {
                            Text(
                                it,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        Button(
                            onClick = {
                                val rawUrl = url.trim()
                                val isValidUrl = rawUrl.isBlank() || runCatching {
                                    val uri = URI(rawUrl)
                                    (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()
                                }.getOrDefault(false)
                                if (!isValidUrl) {
                                    urlError = "Enter a valid link starting with http:// or https://"
                                    return@Button
                                }
                                val attachment = photoFile?.let { file ->
                                    photoMime?.let { mime -> PhotoAttachment(file, mime) }
                                }
                                viewModel.create(
                                    itemName = itemName,
                                    quantityText = quantity.trim().ifBlank { null },
                                    note = note.trim().ifBlank { null },
                                    photo = attachment,
                                    url = rawUrl.ifBlank { null },
                                    brand = brand.trim().ifBlank { null },
                                    packSize = packSize.trim().ifBlank { null },
                                    onCreated = ::clearForm
                                )
                            },
                            enabled = itemName.trim().length >= 2 &&
                                !state.submitting &&
                                urlError == null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (state.submitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.height(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Text("Send request", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            item(key = "list_header") {
                Text(
                    text = "Your requests",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            when {
                state.loading && state.requests.isEmpty() -> item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) { CircularProgressIndicator() }
                }

                state.loadError != null && state.requests.isEmpty() -> item(key = "error") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = state.loadError.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(onClick = { viewModel.load(false) }) { Text("Retry") }
                    }
                }

                state.requests.isEmpty() -> item(key = "empty") {
                    Text(
                        text = "No requests yet. Anything you ask for will appear here with the store's reply.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                else -> items(state.requests, key = { it.id }) { request ->
                    RequestCard(request)
                }
            }
        }
    }
}

@Composable
private fun RequestCard(request: ProductRequest) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(16.dp),
                fill = MaterialTheme.colorScheme.surfaceVariant
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = request.itemName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                StatusBadge(request.status)
            }
            request.quantityText?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            request.note?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            request.staffReply?.let {
                Text(
                    text = "Store reply: $it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.appColors.accentText
                )
            }
        }
    }
}

@Composable
private fun StatusBadge(status: String) {
    val (label, color) = when (status) {
        "accepted" -> "Accepted" to Color(0xFF1D4ED8)
        "added" -> "Added to store" to Color(0xFF15803D)
        "rejected" -> "Not available" to Color(0xFF64748B)
        else -> "Waiting" to Color(0xFFB45309)
    }
    Box(
        modifier = Modifier
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** The bucket's own file-size limit (5 MB), checked before the upload rather than after. */
private const val REQUEST_PHOTO_MAX_BYTES = 5L * 1024 * 1024

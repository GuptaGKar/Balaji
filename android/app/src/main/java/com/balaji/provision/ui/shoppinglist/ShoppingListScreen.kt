package com.balaji.provision.ui.shoppinglist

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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import com.balaji.provision.ui.components.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.balaji.provision.ui.coachmarks.coachMarkTarget
import com.balaji.provision.domain.model.QuantityType
import com.balaji.provision.domain.model.ShoppingListIssue
import com.balaji.provision.domain.model.ShoppingListLine
import com.balaji.provision.domain.model.ShoppingListMatch
import com.balaji.provision.domain.model.formatWeightGrams
import com.balaji.provision.ui.components.liquidGlass
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.theme.appColors

/**
 * Two-column shopping-list notepad.
 *
 * The customer writes an item and a quantity the way they would on paper. The
 * list is saved on the device and matched against the live catalogue, so the
 * button at the bottom can drop every match into the basket in one go. Rows the
 * store cannot match stay on the list and offer a product request instead.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun ShoppingListScreen(
    onBack: () -> Unit,
    onRequestItem: (String) -> Unit = {},
    onOpenCart: () -> Unit = {},
    viewModel: ShoppingListViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    // Attached only to the row that is asking for the cursor, so exactly one Item cell
    // can hold it at a time.
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) { viewModel.refreshMatches() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    /**
     * "Add another item" appends a row at the end of the list, so scroll to it first and
     * only then hand over the keyboard: focusing a row that is still off-screen would
     * either fail or leave the customer staring at a list that jumped under them.
     */
    LaunchedEffect(state.focusLineId) {
        val focusId = state.focusLineId ?: return@LaunchedEffect
        val index = state.lines.indexOfFirst { it.id == focusId }
        // Rows start at LazyColumn index 1: the intro paragraph is always item 0.
        if (state.loaded && index >= 0) {
            listState.animateScrollToItem(index + 1)
            // Wait one frame so the new row exists and its Item cell can take focus.
            withFrameNanos { }
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
        viewModel.consumeFocusRequest(focusId)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Shopping list", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = tr("Back"))
                    }
                },
                actions = {
                    if (state.lines.isNotEmpty()) {
                        TextButton(
                            onClick = viewModel::saveNow,
                            modifier = Modifier.coachMarkTarget("shopping-list-save")
                        ) {
                            Text("Save")
                        }
                        TextButton(onClick = viewModel::clearList) {
                            Text("Clear list")
                        }
                    }
                }
            )
        },
        bottomBar = {
            ShoppingListBottomBar(
                addableCount = state.addableCount,
                adding = state.adding,
                onAdd = viewModel::addMatchedToCart,
                onOpenCart = onOpenCart
            )
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "intro") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Write your list the way you would on paper. We match each row " +
                            "to the store catalogue and add the quantities to your basket.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Use grams or kg for loose items, or a number of packs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!state.loaded) {
                item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            } else if (state.lines.isEmpty()) {
                item(key = "empty") {
                    EmptyShoppingList(onAddLine = viewModel::addLine)
                }
            } else {
                items(state.lines, key = { it.id }) { line ->
                    val match = state.matches.firstOrNull { it.line.id == line.id }
                    ShoppingListRow(
                        line = line,
                        match = match,
                        catalogueReady = state.catalogueReady,
                        // Only the row that asked for the cursor is wired to it.
                        itemFocusRequester = if (line.id == state.focusLineId) focusRequester else null,
                        onItemChange = { viewModel.updateLine(line.id, it, line.quantity) },
                        onQuantityChange = { viewModel.updateLine(line.id, line.item, it) },
                        onRemove = { viewModel.removeLine(line.id) },
                        onRequestItem = { onRequestItem(line.item) }
                    )
                }

                item(key = "add_row") {
                    TextButton(
                        onClick = viewModel::addLine,
                        modifier = Modifier.coachMarkTarget("shopping-list-add")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Add another item", modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ShoppingListRow(
    line: ShoppingListLine,
    match: ShoppingListMatch?,
    catalogueReady: Boolean,
    itemFocusRequester: FocusRequester? = null,
    onItemChange: (String) -> Unit,
    onQuantityChange: (String) -> Unit,
    onRemove: () -> Unit,
    onRequestItem: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(16.dp),
                fill = MaterialTheme.colorScheme.surface
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = line.item,
                    onValueChange = { if (it.length <= 90) onItemChange(it) },
                    label = { Text("Item") },
                    placeholder = { Text("e.g. milk") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1.4f)
                        .then(
                            if (itemFocusRequester != null) {
                                Modifier.focusRequester(itemFocusRequester)
                            } else {
                                Modifier
                            }
                        )
                )
                OutlinedTextField(
                    value = line.quantity,
                    onValueChange = { if (it.length <= 24) onQuantityChange(it) },
                    label = { Text("Quantity") },
                    placeholder = { Text("2 or 500 g") },
                    singleLine = true,
                    modifier = Modifier.weight(0.9f)
                )
                IconButton(onClick = onRemove) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = tr("Remove ${line.item}"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            ShoppingListStatus(
                match = match,
                catalogueReady = catalogueReady,
                onRequestItem = onRequestItem
            )
        }
    }
}

@Composable
private fun ShoppingListStatus(
    match: ShoppingListMatch?,
    catalogueReady: Boolean,
    onRequestItem: () -> Unit
) {
    when {
        !catalogueReady -> StatusLine(
            text = "The catalogue is still loading. Your list is safe.",
            success = null
        )

        match == null -> Unit

        match.canAdd -> StatusLine(
            text = "Adds ${match.product!!.name} · ${matchedQuantityLabel(match)}",
            success = true
        )

        match.issue == ShoppingListIssue.NOT_FOUND -> Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusLine(
                text = "No matching item in the store.",
                success = false,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onRequestItem) {
                Text("Request")
            }
        }

        else -> StatusLine(
            text = match.message ?: "This row cannot be added yet.",
            success = false
        )
    }
}

@Composable
private fun StatusLine(
    text: String,
    success: Boolean?,
    modifier: Modifier = Modifier
) {
    val tint = when (success) {
        true -> MaterialTheme.appColors.accentText
        false -> MaterialTheme.colorScheme.error
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (success != null) {
            Icon(
                imageVector = if (success) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = tint
        )
    }
}

@Composable
private fun EmptyShoppingList(onAddLine: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(18.dp),
                fill = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Your list is empty",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Add the first item you need. The list stays on this phone until you clear it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onAddLine) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Add an item", modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun ShoppingListBottomBar(
    addableCount: Int,
    adding: Boolean,
    onAdd: () -> Unit,
    onOpenCart: () -> Unit
) {
    Surface(
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onAdd,
                enabled = addableCount > 0 && !adding,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (adding) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text(
                        text = when (addableCount) {
                            0 -> "Add to basket"
                            1 -> "Add 1 item to basket"
                            else -> "Add $addableCount items to basket"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            TextButton(onClick = onOpenCart) {
                Text("Basket")
            }
        }
    }
}

private fun matchedQuantityLabel(match: ShoppingListMatch): String {
    val product = match.product ?: return ""
    val qty = match.qtyBase ?: return ""
    return if (product.quantityType == QuantityType.WEIGHTED) {
        formatWeightGrams(qty)
    } else {
        "$qty ${product.unitLabel}"
    }
}

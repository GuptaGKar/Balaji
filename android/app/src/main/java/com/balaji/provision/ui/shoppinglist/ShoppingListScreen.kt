package com.balaji.provision.ui.shoppinglist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.QuantityType
import com.balaji.provision.domain.model.SavedShoppingList
import com.balaji.provision.domain.model.ShoppingListIssue
import com.balaji.provision.domain.model.ShoppingListLine
import com.balaji.provision.domain.model.ShoppingListMatch
import com.balaji.provision.domain.model.formatRupees
import com.balaji.provision.domain.model.formatWeightGrams
import com.balaji.provision.domain.model.lineTotalPaise
import com.balaji.provision.ui.coachmarks.coachMarkTarget
import com.balaji.provision.ui.components.MoneyText
import com.balaji.provision.ui.components.OutlinedTextField
import com.balaji.provision.ui.components.ProductThumb
import com.balaji.provision.ui.components.TextButton
import com.balaji.provision.ui.components.liquidGlass
import com.balaji.provision.ui.i18n.LocalAppStrings
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.BalajiText
import com.balaji.provision.ui.theme.appColors

/**
 * The customer's shopping list.
 *
 * A whole list can be typed, pasted or spoken into one box, or written one item at a time in two
 * boxes. Every line shows the product it found, which the customer can change. Adding to the
 * basket ticks lines off instead of removing them, so the same list works again next month.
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
    val strings = LocalAppStrings.current
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    // Attached only to the row that is asking for the cursor, so exactly one Item cell
    // can hold it at a time.
    val focusRequester = remember { FocusRequester() }
    var changingLineId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSavedLists by rememberSaveable { mutableStateOf(false) }
    var speaking by rememberSaveable { mutableStateOf(false) }

    if (speaking) {
        SpeakListSheet(
            heard = viewModel.heard.collectAsState().value,
            hints = remember { viewModel.speechHints() },
            onHeard = viewModel::hear,
            onRemove = viewModel::removeHeard,
            onAdd = {
                viewModel.addHeard()
                speaking = false
            },
            onDismiss = { speaking = false }
        )
    }

    LaunchedEffect(Unit) { viewModel.refreshMatches() }

    LaunchedEffect(state.message) {
        state.message?.let { message ->
            val result = snackbarHostState.showSnackbar(
                message = strings.text(message),
                actionLabel = if (state.undo != null) strings.text("Undo") else null
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.undoRemoval()
            viewModel.consumeMessage()
        }
    }

    // The add box and, when there are any, the suggestions come before the rows.
    val rowsStartAt = if (state.suggestions.isEmpty()) 1 else 2
    LaunchedEffect(state.focusLineId) {
        val focusId = state.focusLineId ?: return@LaunchedEffect
        val index = state.lines.indexOfFirst { it.id == focusId }
        if (state.loaded && index >= 0) {
            listState.animateScrollToItem(index + rowsStartAt)
            // Wait one frame so the new row exists and its Item cell can take focus.
            withFrameNanos { }
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
        viewModel.consumeFocusRequest(focusId)
    }

    state.lines.firstOrNull { it.id == changingLineId }?.let { line ->
        ProductOptionsSheet(
            line = line,
            options = remember(line.item) { viewModel.optionsFor(line) },
            chosenId = state.matches.firstOrNull { it.line.id == line.id }?.product?.id,
            onChoose = {
                viewModel.chooseProduct(line.id, it)
                changingLineId = null
            },
            onDismiss = { changingLineId = null }
        )
    }

    if (showSavedLists) {
        SavedListsSheet(
            lists = state.savedLists,
            canSave = state.lines.any { !it.isBlank },
            onSave = {
                viewModel.saveAs(it)
                showSavedLists = false
            },
            onUse = {
                viewModel.useSaved(it)
                showSavedLists = false
            },
            onDelete = viewModel::deleteSaved,
            onDismiss = { showSavedLists = false }
        )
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
                    TextButton(
                        onClick = { showSavedLists = true },
                        modifier = Modifier.coachMarkTarget("shopping-list-save")
                    ) {
                        Text("Saved lists")
                    }
                    if (state.lines.isNotEmpty()) {
                        IconButton(onClick = viewModel::clearList) {
                            Icon(Icons.Filled.Delete, contentDescription = tr("Clear list"))
                        }
                    }
                }
            )
        },
        bottomBar = {
            ShoppingListBottomBar(
                addableCount = state.addableCount,
                canStartAgain = state.canStartAgain,
                adding = state.adding,
                onAdd = viewModel::addMatchedToCart,
                onStartAgain = viewModel::startAgain,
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "add_box") {
                AddBox(onAdd = viewModel::addText, onSpeak = { speaking = true })
            }

            if (state.suggestions.isNotEmpty()) {
                item(key = "suggestions") {
                    BoughtBefore(state.suggestions, onAdd = viewModel::addSuggestion)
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
            } else {
                items(state.lines, key = { it.id }) { line ->
                    ShoppingListRow(
                        line = line,
                        match = state.matches.firstOrNull { it.line.id == line.id },
                        catalogueReady = state.catalogueReady,
                        // Only the row that asked for the cursor is wired to it.
                        itemFocusRequester = if (line.id == state.focusLineId) focusRequester else null,
                        onEdit = { item, quantity -> viewModel.updateLine(line.id, item, quantity) },
                        onDone = { viewModel.setDone(line.id, it) },
                        onChange = { changingLineId = line.id },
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
                        Text(
                            if (state.lines.isEmpty()) "Add items one by one" else "Add another item",
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ListCard(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(BalajiDesign.RadiusCard)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(shape = shape, fill = MaterialTheme.colorScheme.surface),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) { content() }
}

/** One box for a whole list: typed, pasted from a chat, or spoken. */
@Composable
private fun AddBox(onAdd: (String) -> Unit, onSpeak: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    fun submit() {
        if (text.isBlank()) return
        onAdd(text)
        text = ""
        focus.clearFocus()
    }
    ListCard {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Type or paste your list") },
                placeholder = { Text("chini 2 kg, atta 5 kg, doodh 2") },
                trailingIcon = {
                    IconButton(onClick = onSpeak) {
                        Icon(
                            Icons.Filled.Mic,
                            contentDescription = tr("Speak your list"),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(BalajiDesign.RadiusControl)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { clipboard.getText()?.text?.let(onAdd) }) {
                    Icon(
                        Icons.Filled.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("Paste a list", modifier = Modifier.padding(start = 6.dp))
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = ::submit, enabled = text.isNotBlank()) { Text("Add") }
            }
        }
    }
}

@Composable
private fun BoughtBefore(products: List<Product>, onAdd: (Product) -> Unit) {
    Column {
        Text(
            "You bought before",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(products, key = { it.id }) { product ->
                AssistChip(
                    onClick = { onAdd(product) },
                    label = { Text(product.name, localize = false, maxLines = 1) },
                    leadingIcon = {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                )
            }
        }
    }
}

@Composable
private fun ShoppingListRow(
    line: ShoppingListLine,
    match: ShoppingListMatch?,
    catalogueReady: Boolean,
    itemFocusRequester: FocusRequester?,
    onEdit: (item: String, quantity: String) -> Unit,
    onDone: (Boolean) -> Unit,
    onChange: () -> Unit,
    onRemove: () -> Unit,
    onRequestItem: () -> Unit
) {
    // A line that found its product folds up to that product; anything else keeps its boxes open.
    var editing by rememberSaveable(line.id) { mutableStateOf(line.isBlank) }
    val product = match?.product?.takeIf { match.canAdd || line.done }
    ListCard {
        Column(
            modifier = Modifier.padding(start = 4.dp, end = 10.dp, top = 8.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (editing || (product == null && !line.done)) {
                LineFields(line, itemFocusRequester, onEdit, onDone = { editing = false })
            }
            if (product != null || line.done) {
                FoundProduct(
                    line = line,
                    match = match,
                    product = product,
                    onDone = onDone,
                    onChange = onChange,
                    onEdit = if (editing) null else ({ editing = true }),
                    onRemove = onRemove
                )
            } else {
                Row(
                    modifier = Modifier.padding(start = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        LineProblem(match, catalogueReady, onRequestItem)
                    }
                    RemoveLine(line, onRemove)
                }
            }
        }
    }
}

@Composable
private fun RemoveLine(line: ShoppingListLine, onRemove: () -> Unit) {
    IconButton(onClick = onRemove, modifier = Modifier.size(BalajiDesign.ControlHeight)) {
        Icon(
            Icons.Filled.Delete,
            contentDescription = tr("Remove ${line.item}"),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** Item and quantity in their own boxes, for writing a list one item at a time. */
@Composable
private fun LineFields(
    line: ShoppingListLine,
    itemFocusRequester: FocusRequester?,
    onEdit: (item: String, quantity: String) -> Unit,
    onDone: () -> Unit
) {
    // The boxes keep their own text: reading it back from the list is late and drops letters.
    var item by rememberSaveable(line.id) { mutableStateOf(line.item) }
    var quantity by rememberSaveable(line.id) { mutableStateOf(line.quantity) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = item,
            onValueChange = {
                if (it.length <= 90) {
                    item = it
                    onEdit(item, quantity)
                }
            },
            label = { Text("Item") },
            placeholder = { Text("e.g. milk") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier
                .weight(1.4f)
                .then(itemFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
        )
        OutlinedTextField(
            value = quantity,
            onValueChange = {
                if (it.length <= 24) {
                    quantity = it
                    onEdit(item, quantity)
                }
            },
            label = { Text("Quantity") },
            placeholder = { Text("2 or 500 g") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                onDone()
                defaultKeyboardAction(ImeAction.Done)
            }),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun FoundProduct(
    line: ShoppingListLine,
    match: ShoppingListMatch?,
    product: Product?,
    onDone: (Boolean) -> Unit,
    onChange: () -> Unit,
    onEdit: (() -> Unit)?,
    onRemove: () -> Unit
) {
    val name = product?.name ?: line.item
    val struck = TextDecoration.LineThrough.takeIf { line.done }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val tick = tr("Done")
        Checkbox(
            checked = line.done,
            onCheckedChange = onDone,
            modifier = Modifier.semantics { contentDescription = "$tick: $name" }
        )
        ProductThumb(name = name, imageUrl = product?.imagePath, size = 52)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                name,
                localize = false,
                style = BalajiText.ProductName,
                textDecoration = struck,
                color = if (line.done) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                listOfNotNull(line.item.takeIf { !it.equals(name, ignoreCase = true) }, match?.let(::matchedQuantityLabel))
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                localize = false,
                style = BalajiText.Metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            match?.insteadOf?.takeIf { !line.done }?.let {
                Text(
                    "${it.name} is out of stock.",
                    style = BalajiText.Metadata,
                    color = MaterialTheme.appColors.warning
                )
            }
            if (product != null && !line.done) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    LineAction("Change", onChange)
                    if (onEdit != null) LineAction("Edit", onEdit)
                }
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (product != null && match?.qtyBase != null) {
                MoneyText(
                    text = formatRupees(lineTotalPaise(product.pricePaise, product.priceBasisQty, match.qtyBase)),
                    style = BalajiText.Price
                )
            }
            RemoveLine(line, onRemove)
        }
    }
}

/** A short text action under a product, lined up with its name. */
@Composable
private fun LineAction(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = BalajiDesign.ControlHeight)
            .widthIn(min = BalajiDesign.ControlHeight),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.appColors.accentText
        )
    }
}

@Composable
private fun LineProblem(
    match: ShoppingListMatch?,
    catalogueReady: Boolean,
    onRequestItem: () -> Unit
) {
    when {
        !catalogueReady -> StatusLine("The catalogue is still loading. Your list is safe.", problem = false)
        match == null || match.issue == ShoppingListIssue.EMPTY_ITEM -> Unit
        match.issue == ShoppingListIssue.NOT_FOUND -> Row(verticalAlignment = Alignment.CenterVertically) {
            StatusLine("No matching item in the store.", problem = true, modifier = Modifier.weight(1f))
            TextButton(onClick = onRequestItem) { Text("Request") }
        }
        else -> StatusLine(match.message ?: "This row cannot be added yet.", problem = true)
    }
}

@Composable
private fun StatusLine(text: String, problem: Boolean, modifier: Modifier = Modifier) {
    val tint = if (problem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (problem) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(text, style = MaterialTheme.typography.bodySmall, color = tint)
    }
}

/** Every product a line could mean, so the customer can pick another brand or size. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductOptionsSheet(
    line: ShoppingListLine,
    options: List<Product>,
    chosenId: String?,
    onChoose: (Product) -> Unit,
    onDismiss: () -> Unit
) {
    ListSheet(onDismiss) {
        item(key = "title") { SheetTitle("Choose a product", line.item) }
        items(options, key = { it.id }) { product ->
            ListCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = product.isInStock) { onChoose(product) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProductThumb(name = product.name, imageUrl = product.imagePath, size = 48)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(product.name, localize = false, style = BalajiText.ProductName, maxLines = 2)
                        Text(
                            if (product.isInStock) product.packLabel else "Out of stock",
                            style = BalajiText.Metadata,
                            color = if (product.isInStock) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                        )
                    }
                    MoneyText(text = formatRupees(product.shownPricePaise), style = BalajiText.Price)
                    if (product.id == chosenId) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = tr("Selected"),
                            tint = MaterialTheme.appColors.success
                        )
                    }
                }
            }
        }
    }
}

/** Lists kept under a name: save this one, or bring an earlier one back. */
@Composable
private fun SavedListsSheet(
    lists: List<SavedShoppingList>,
    canSave: Boolean,
    onSave: (String) -> Unit,
    onUse: (SavedShoppingList) -> Unit,
    onDelete: (SavedShoppingList) -> Unit,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    ListSheet(onDismiss) {
        item(key = "title") { SheetTitle("Saved lists", null) }
        if (canSave) {
            item(key = "save") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 40) name = it },
                        label = { Text("Name this list") },
                        placeholder = { Text("Monthly ration") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text("Save") }
                }
            }
        }
        if (lists.isEmpty()) {
            item(key = "none") {
                Text(
                    "No saved lists yet. Write a list, then save it here to use it again.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(lists, key = { it.id }) { list ->
            ListCard {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(list.name, localize = false, style = BalajiText.ProductName)
                        Text(
                            if (list.lines.size == 1) "1 item" else "${list.lines.size} items",
                            style = BalajiText.Metadata,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { onUse(list) }) { Text("Use") }
                    IconButton(onClick = { onDelete(list) }) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = tr("Remove ${list.name}"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetTitle(title: String, detail: String?) {
    Column {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (detail != null) {
            Text(
                detail,
                localize = false,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListSheet(
    onDismiss: () -> Unit,
    content: LazyListScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        LazyColumn(
            modifier = Modifier
                .navigationBarsPadding()
                .heightIn(max = 560.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
private fun ShoppingListBottomBar(
    addableCount: Int,
    canStartAgain: Boolean,
    adding: Boolean,
    onAdd: () -> Unit,
    onStartAgain: () -> Unit,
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
                onClick = if (canStartAgain) onStartAgain else onAdd,
                enabled = (canStartAgain || addableCount > 0) && !adding,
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
                        text = when {
                            canStartAgain -> "Use this list again"
                            addableCount == 0 -> "Add to basket"
                            addableCount == 1 -> "Add 1 item to basket"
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
        "$qty × ${product.packLabel}"
    }
}

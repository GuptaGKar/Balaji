# Lazy Layout Performance

> Source: official Android docs (`kb://android/develop/ui/compose/lists`, `kb://android/agents/skills/jetpack-compose/jetpack-compose-performance/references/lazy-layouts`).
> **Scope guard**: lazy identity guidance applies to `LazyColumn`, `LazyRow`, lazy grids and Pager; `contentType` applies to lazy lists and grids, not Pager, which has no such parameter. Never flag `Column`/`Row`/`Box` loops for a missing `key` or `contentType`.

## 1. Set stable keys; use `contentType` for heterogeneous lists and grids

```kotlin
LazyColumn {
    items(
        items = itemList,
        key = { it.id },              // identity: keeps item state across reorder/insert/remove
        contentType = { it.type },    // slot reuse: items of the same visual type share composition slots
    ) { item -> ItemRow(item) }
}
```

- `key` must be `Bundle`-saveable (lazy lists persist state with `rememberSaveable`): use `Int`/`Long`/`String`. Prefer `Int`/`Long` (cheaper hashing). Custom classes only if `Parcelable`/`Serializable`.
- Keys must be unique and deterministic. Never use `hashCode()` or the list index.
- The default `contentType` is `null`; null types are compatible for reuse and work for homogeneous items. For heterogeneous lists and grids, specify visual types to improve reuse between compatible items. Pager has no `contentType` parameter.

## 2. No per-item index scans

```kotlin
// ❌ O(N²): indexOf per item, and IndexOutOfBounds during async mutation
items(itemList, key = { it.id }) { item -> ItemRow(itemList.indexOf(item), item) }

// ✅ Index comes with the item
itemsIndexed(itemList, key = { _, item -> item.id }) { index, item -> ItemRow(index, item) }
```

## 3. Selection state: `Set` + deferred read

```kotlin
// ❌ mutableStateListOf → O(N) contains/remove; reading it in items{} invalidates the whole section
val selected = remember { mutableStateListOf<String>() }

// ✅ O(1) lookup; read deferred to the leaf via a lambda provider
var selectedIds by remember { mutableStateOf(emptySet<String>()) }   // or mutableStateSetOf()
TopicChip(topic, isSelectedProvider = { topic.id in selectedIds }, onToggle = { /* ... */ })

@Composable
fun TopicChip(topic: Topic, isSelectedProvider: () -> Boolean, onToggle: () -> Unit) {
    val isSelected = isSelectedProvider()   // read happens in the leaf scope
    /* ... */
}
```

## 4. Do not wrap collection sizes in `derivedStateOf`

`list.size` / `list.isEmpty()` is an `O(1)` read. `derivedStateOf` adds a wrapper object, snapshot record tracking, and observers that cost more than the read itself.

## 5. Small, bounded lists do not need lazy layouts

For roughly 1–10 static or bounded items (chips, tags, form rows) a plain `Row`/`Column` with `forEach` avoids virtualization, measurement, and prefetch overhead. Benchmark before applying broadly.

## 6. Hoist shared `Flow` collection out of items

```kotlin
// ❌ Every visible item subscribes to the same flow → one emission recomposes all of them
@Composable fun FeedItem(p: Post) { val s by idleFlow.collectAsState(0L) /* ... */ }

// ✅ Collect once above the LazyColumn, pass a primitive down
val seconds by idleFlow.collectAsStateWithLifecycle(0L)
LazyColumn { items(posts, key = { it.id }) { FeedItem(it, isDwellTriggered = seconds >= 5L) } }
```

## 7. Resolve `CompositionLocal`s once, outside the items

Do not read `LocalContext.current`, `LocalDensity.current`, `LocalSharedTransitionScope.current`, etc. inside each item. Read once in the parent and pass the resolved values as parameters.

## 8. No impression logging in `LaunchedEffect` inside items

Lazy items are pre-composed before they enter the viewport. Use `Modifier.onVisibilityChanged(minFractionVisible, minDurationMs)` — see `compose-modifier-system/references/layout-phase.md`.

## 9. Gate shared transitions behind visibility

`Modifier.sharedBounds` / `sharedElement` on every item allocates modifiers and tracking state even for off-screen prefetched items. Attach them only after `onVisibilityChanged` reports the item visible. See `compose-animations`.

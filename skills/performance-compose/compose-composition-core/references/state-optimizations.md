# State and Snapshot Optimizations

> Source: `kb://android/agents/skills/jetpack-compose/jetpack-compose-performance/references/state-and-stability`.

## `remember` keys and slot cost

- Pass **every** input referenced inside `remember { }` as a key. `remember` stores `keys + 1` objects in the slot table and compares keys on each recomposition — use it only when the allocation is heavy or identity must be preserved.
- Never pass snapshot state values (`state.value`) as keys around `derivedStateOf`; pass the `State` instance itself only if the instance can change.

## Redundant state wrapping (`Write → Read`, not a backwards write)

```kotlin
// ❌ Extra slot + MutableState snapshot overhead for a value overwritten immediately
var path by remember { mutableStateOf(Path()) }
path = viewModel.getPath()

// ✅ Plain local val, or read it inside the phase that needs it (drawWithCache)
val path = viewModel.getPath()
```

A *backwards write* strictly requires a **read of the state before the write** in the same composition (or a Composition read followed by a Layout/Draw write). Do not flag a write at the top of a composable that precedes every read.

## Whole-collection updates: `neverEqualPolicy()`

`mutableStateListOf` tracks each element mutation. When fine-grained tracking is not needed:

```kotlin
class ActiveQueue {
    private val list = mutableListOf<Item>()
    val items = mutableStateOf(list, neverEqualPolicy())
    fun enqueue(item: Item) { list.add(item); items.value = list } // load-bearing assignment
}
```

## Repeated reads of `SnapshotStateList`

- Call `.toList()` once for repeated queries or iterations — avoids per-element read observation.
- Extract repeated `State` property reads into a local `val` at the top of the block.
- Do not read Compose `State` inside custom property setters; use a raw backing field and batch multi-property updates.

## Trivial derivations

```kotlin
var isLocked by mutableStateOf(false)
val isReady: Boolean get() = !isLocked      // ✅ plain getter; no derivedStateOf needed
```

See `derived-state.md` for `computedStateOf` (Compose 1.13+) vs `derivedStateOf`, and for replacing `produceState` + `snapshotFlow` with synchronous derivation.

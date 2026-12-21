# Derived State

> Source: official Android docs — `kb://android/agents/skills/jetpack-compose/jetpack-compose-performance/references/state-and-stability`.

`derivedStateOf` creates snapshot state computed from other snapshot states.

## Two Benefits

1. **Limits recomposition scope** — defines its own observing scope separate from parent.
2. **Filters updates** — recomposes only when the **result** changes (equality check), not every input tick.

## When to Use

| Scenario | Use `derivedStateOf`? |
|----------|----------------------|
| Scroll position → boolean (`isAtTop`) | ✅ output changes rarely |
| `user.name` from stable `user` | ❌ output equals input — no benefit |
| Hoisted state holder: derived property from backing state | ✅ prevents unrelated property changes from invalidating readers |

## Scroll Pattern

```kotlin
// ❌ Reads index in parent — recomposes parent on every scroll tick
val isAtTop = listState.firstVisibleItemIndex == 0

// ✅ Recomposes only when boolean flips
val isAtTop by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
```

Alternative: read `firstVisibleItemIndex` directly in the narrow scope that needs it (e.g., FAB lambda).

## `computedStateOf` (Compose 1.13+) vs `derivedStateOf`

Check the project's Compose version (`libs.versions.toml`) before using `computedStateOf`.

| | `computedStateOf` (1.13+) | `derivedStateOf` |
|---|---|---|
| Caching | None — recomputes on **every read** | Caches until dependencies change |
| First read | Slightly faster (no cache init) | Slightly slower |
| Repeated reads | Slower (re-executes) | Faster (cached) |
| Invalidation | **Significantly faster** (no cache write-back/apply-listener dispatch) | Slower when inputs change often |

Rules:

1. **Simple conditions over fast-changing inputs** (scroll offset, slider) → `remember { computedStateOf { scrollState.value > 0 } }` on 1.13+, `remember { derivedStateOf { ... } }` on `< 1.13`.
2. **Heavy calculation read many times per composition** → `derivedStateOf` (caching pays off). For trivial calculations `derivedStateOf` only wins when read about `10 / numberOfStatesReadPerCalculation` times per composition without invalidating between reads.
3. **Trivial property lookups / inverted booleans** → a plain Kotlin getter (`val isReady get() = !isLocked`), no derived state at all.
4. **Never `produceState` + `snapshotFlow` for synchronous derivations** — it adds a coroutine, context switch and flow dispatch:

```kotlin
// ❌ Coroutine + flow dispatch for a synchronous derivation
val isTop by produceState(true, scrollState) {
    snapshotFlow { scrollState.firstVisibleItemIndex == 0 }.collect { value = it }
}
// ✅ 1.13+
val isTop by remember { computedStateOf { scrollState.firstVisibleItemIndex == 0 } }
// ✅ < 1.13
val isTop by remember { derivedStateOf { scrollState.firstVisibleItemIndex == 0 } }
```

5. **Do not wrap `list.size`** or other `O(1)` property reads in either API.

## Mandatory `remember` Wrapper

```kotlin
val show by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } } // ✅
val show by derivedStateOf { ... }                                               // ❌ new object every recomposition
```

## The Keys Trap — CRITICAL

`derivedStateOf` observes **snapshot state only**, NOT composable parameters.

```kotlin
// ❌ threshold changes ignored — stale closure
val enabled by remember { derivedStateOf { password.length > threshold } }

// ✅ threshold is a remember key
val enabled by remember(threshold) { derivedStateOf { password.length > threshold } }
```

**Rule:** parameters → `remember` keys. Snapshot reads → inside `derivedStateOf` lambda (never as keys).

## Hoisted State Holder Pattern

```kotlin
class MapState {
    private val _location = mutableStateOf<Position?>(null)
    val latitude by derivedStateOf { _location.value?.latitude }  // reader recomposes only if latitude changes
    val longitude get() = _location.value?.longitude              // reader recomposes on ANY _location change
}
```

Use `derivedStateOf` for derived properties when readers should NOT react to unrelated backing-state changes.

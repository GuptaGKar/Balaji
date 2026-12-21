# Effects: Threading, Cost, and Ordering

> Source: `kb://android/develop/ui/compose/side-effects` and `kb://android/agents/skills/jetpack-compose/jetpack-compose-performance/references/effects-and-threading`.

## Never run side effects in the composable body

Composition can run multiple times, be abandoned, or run in parallel. Wrap side effects in `SideEffect`, `LaunchedEffect`, or event callbacks. Cache heavy allocations (formatters, `Path`) and expensive computations with `remember(keys)`.

## Synchronous work → `SideEffect`, not `LaunchedEffect`

`LaunchedEffect` allocates a coroutine launcher and dispatches a coroutine even when nothing suspends.

```kotlin
// ❌ Coroutine for a non-suspend call
LaunchedEffect(itemId) { analyticsTracker.trackScreenView(itemId) }

// ✅ Compose 1.12+: keyed SideEffect
SideEffect(itemId) { analyticsTracker.trackScreenView(itemId) }

// ✅ Compose < 1.12: SideEffect takes no keys — track the last value in a remembered holder
val last = remember { object { var id: String? = null } }
SideEffect { if (last.id != itemId) { last.id = itemId; analyticsTracker.trackScreenView(itemId) } }
```

Check the project's Compose version first. Never use `DisposableEffect(keys) { …; onDispose {} }` with an **empty** `onDispose` as a keyed synchronous trigger.

## Execution order and cost

Order when composition changes are applied: `DisposableEffect` → `SideEffect` → `LaunchedEffect` (dispatched asynchronously on the composition's `CoroutineContext`; **not** guaranteed to run after Layout/Draw — use `onPlaced`/`onSizeChanged`/`onLayoutRectChanged` if you need bounds).

| Effect | Cost |
|--------|------|
| `SideEffect` | Cheapest — runs on each successful composition, no lifecycle registration |
| `DisposableEffect` | Moderate — registers callbacks; `onDispose` runs on key change/exit |
| `LaunchedEffect` | Highest — coroutine launch, plus cancellation/teardown when keys change |

Avoid cycling `LaunchedEffect` keys during animations or fast scrolling.

## Reduce the number of effects

Merge several `LaunchedEffect(Unit)` blocks into one with nested `launch { }`. Guard optional effects (`if (callback != null) LaunchedEffect(…)`) so you do not allocate empty effect nodes.

## Main-thread offloading

Blocking I/O, file parsing, and database calls go to `withContext(Dispatchers.IO)` (typically inside `produceState`), never on the composition dispatcher.

## Flow collection

`collectAsStateWithLifecycle()` for flows that drive background work on Android; `collectAsState()` only for lightweight in-memory `StateFlow`s or non-Android sources. In CMP `commonMain`, check the lifecycle-runtime-compose version gate in `_shared/cmp-platform.md`.

## Lazy lists

- Register `BroadcastReceiver`s and system listeners once at screen level with `DisposableEffect` — never per lazy item.
- **No impression logging in `LaunchedEffect`/`DisposableEffect` inside lazy items**: items are prefetched/pre-composed before they are visible, producing false impressions. Use `Modifier.onVisibilityChanged(minFractionVisible, minDurationMs)`.

## Replace legacy timers

`Handler.postDelayed` / `TimerTask` → `LaunchedEffect` + `delay()`. Use `rememberUpdatedState` for callbacks referenced by long-running or looping effects.

## API selection

| Use case | API |
|----------|-----|
| Coroutine tied to composable lifecycle | `LaunchedEffect(keys)` |
| Synchronous cleanup on exit | `DisposableEffect(keys)` |
| Coroutine from a UI callback | `rememberCoroutineScope()` |
| Compose State → Flow | `snapshotFlow { }` |
| Synchronous keyed trigger / sync non-Compose state | `SideEffect` / `SideEffect(keys)` (1.12+) |

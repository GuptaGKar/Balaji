# Stability and Strong Skipping Mode

## Three Type Categories

| Category | Examples | Safe to pass down? |
|----------|----------|-------------------|
| **Immutable** | `String`, `Int`, `Boolean`, flat `val`-only data classes | Always |
| **Stable** | `State<T>`, function types, state holders (`LazyListState`, `@Stable` classes) | Yes — changes are observable |
| **Unstable** | `List`/`Set`/`Map`, `MutableList`, ViewModels, classes with `var` | Still skippable via `===` under Strong Skipping when the same instance is passed |

## Strong Skipping Mode (default since Kotlin 2.0.20)

Changes how Compose compares arguments during skip decisions:

| Type | Comparison |
|------|------------|
| Stable / immutable | `==` (structural equality) |
| Unstable | `===` (reference equality) |

Applies to: composable parameters, `remember` keys, effect keys.

**Also introduces:** automatic lambda memoization — all lambdas in composables wrapped in `remember(capturedVars) { { ... } }`. Opt out with `@DontMemoize`.

> Debug builds disable Strong Skipping — profile release/benchmark builds only.

## Collections and `ImmutableList` — be careful

`List`, `Set`, `Map` are inferred **unstable** (mutable implementations exist). Under Strong Skipping an unstable parameter is still **skipped when the same instance (`===`) is passed**. So `List<T>` already skips in `O(1)`.

Replacing `List<T>` with `kotlinx.collections.immutable.ImmutableList<T>`, or adding `@Immutable`/`@Stable`/`stability_config` entries to collection-holding models, switches the comparison to structural `.equals()` — **`O(N)` on every recomposition pass**. For large collections or lazy layouts this can cost more than recomposing.

**Parameter unwrapping pitfall**: a parent receives `data class Model(val items: ImmutableList<Item>)` (compared with `.equals()` → `O(N)`), then passes `model.items` to a child. The compiler cannot propagate the parent's dirty flag for the unwrapped value, so the child runs `O(N)` `.equals()` **a second time**. Flag this only when ALL hold: caller and callee are both skippable `@Composable`s (not plain functions or `LazyListScope` DSL); the parent is a `@Composable` parameter with structural `.equals()`; and the unwrapped property is an `ImmutableList` (never a plain `List`/`Set`/`Map` or primitive).

```kotlin
// ✅ Same instance → O(1) `===` skip; pass only what each child needs
data class FeedState(val feedId: String, val items: List<FeedItem>)

@Composable fun FeedScreen(state: FeedState) {
    FeedHeader(feedId = state.feedId)   // primitive
    FeedList(items = state.items)       // standard List, compared by reference
}
```

## Enforcing Stability — be selective

- Flat `data class`es of `val` primitives/`String` in Compose-compiled modules are **already inferred stable** — do not add `@Immutable`.
- Add `@Stable`/`@Immutable` only when the compiler cannot infer stability (class from a non-Compose module, interface) **and** a source (Room, reducer) re-allocates equal instances on every emission **and** the class is small, flat, collection-free, with a trivial `O(1)` `.equals()`.
- `@Stable` on **state holders** backed by snapshot state, and on interfaces whose implementations honor the contract, remains correct.
- **Removal scope guard**: recommend removing existing `@Stable`/`@Immutable`/`ImmutableList` only when the model feeds a **lazy layout** with a **large dataset or deep nested collections** (e.g. `Post` with `List<Paragraph>`). Leave annotations on non-lazy or small-collection models untouched; never mass-grep and flag them.

## Skipping Is Not Free

Every parameter of a skippable composable is stored in the slot table (as if `remember`ed) and compared on each recomposition. A composable that skips after a 3 ms deep `.equals()` is slower than one that recomposes in 0.2 ms. Once recomposition is scheduled, skipping one composable saves little — so:

1. Prefer few, cheap-to-compare arguments (primitives, `Dp`, standard `List` references).
2. **Avoid unnecessary compositions** by deferring fast-changing reads to Layout/Draw (lambda modifiers, `graphicsLayer`).
3. Keep composables cheap to execute.
4. Merge related effects/state to reduce slot-table overhead.
5. **Benchmark** (Macrobenchmark/Microbenchmark); recomposition counts alone prove nothing.

## Compiler Reports

```kotlin
composeCompiler {
    reportsDestination = layout.buildDirectory.dir("compose_compiler")
}
```

Look for `restartable skippable` (good) vs `unstable` parameters (investigate).

## Common Unstable Chain

```
unstable class ScreenUiState { unstable val user: User? }
unstable class User { unstable val tags: List<String> }
```

Under Strong Skipping this is usually **not a problem**: the chain still skips by `===` when the instance is unchanged. Before "fixing" it, confirm with a benchmark that recomposition is a bottleneck, and check that new instances are not being allocated on every emission. Do **not** reach for `PersistentList`/`ImmutableList`.

## Passing State Objects

```kotlin
fun UserItem(user: User)                    // ✅ pass value
fun UserItem(userProvider: () -> User)      // ✅ defer read
fun UserItem(userState: State<User>)        // ❌ exposes storage mechanism
```

## Skip Decision Summary

Composable skips recomposition when ALL parameters are unchanged per their stability comparison rules. One unstable parameter compared by reference can force recomposition even if contents are equal.

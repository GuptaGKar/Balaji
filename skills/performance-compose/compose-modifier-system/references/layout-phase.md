# Layout Phase

## What Layout Does

Calculates width, height, x, y for each node. Does NOT draw pixels.

## Constraint Flow

```
Parent constraints ↓ measure children ↑ decide own size ↓ place children ↓
```

Parent `layout` modifier runs first; to know its size it measures children; placement flows top-down after measurement completes.

## `layout` Modifier

Universal layout-phase hook implementing `LayoutModifierNode`:

```kotlin
Modifier.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        placeable.place(x, y)
    }
}
```

Can transform constraints passed to child and placement relative to parent.

## `offset` — Layout vs Composition

| API | Phase | Use when |
|-----|-------|----------|
| `Modifier.offset(x, y)` | Composition reads values | Static or rarely changing offsets |
| `Modifier.offset { IntOffset(x, y) }` | Layout lambda | Scroll, animation, frequent changes |

Coordinates in lambda overload are **pixels** (`IntOffset`), not `Dp`.

## `padding` Internals

Layout modifier — reduces constraints passed to child, expands parent's measured size. Order relative to `size`/`fillMaxWidth` changes which dimension includes padding.

## Custom `Layout` Composable

For multi-child layouts without existing primitives. Receives `MeasurePolicy` — full control over measuring and placing multiple children.

## Performance Rules

- Measure each child once per layout pass
- Avoid reading snapshot state in Composition when only position changes — use layout lambda
- Deep modifier chains with layout modifiers: order determines constraint transformations

## Coordinates, Bounds, and Visibility — Avoid `onGloballyPositioned`

> Source: `kb://android/agents/skills/jetpack-compose/jetpack-compose-performance/references/layouts`.

`Modifier.onGloballyPositioned` can fire on every frame whenever an ancestor moves (scroll, animation) and is a frequent cause of dropped frames and layout feedback loops. Pick the narrowest API:

| Need | Use |
|------|-----|
| Item entered the viewport / dwell (impressions, deferring shared transitions) | `Modifier.onVisibilityChanged(minFractionVisible, minDurationMs) { visible -> }` |
| Width/height only | `Modifier.onSizeChanged` (ignores position shifts) |
| Position relative to the parent after placement | `Modifier.onPlaced` |
| Root/window/screen bounds, throttled | `Modifier.onLayoutRectChanged(throttleMillis, debounceMillis)` |
| Coordinates at the moment of an event, inside a custom modifier | `requireLayoutCoordinates()` in the `Modifier.Node` handler (see `custom-modifier-nodes.md`) |
| Tap position in composable code | `Modifier.pointerInput { detectTapGestures { offset -> } }` |

```kotlin
Box(
    Modifier.onVisibilityChanged(minFractionVisible = 0.5f, minDurationMs = 500L) { visible ->
        if (visible) analytics.logImpression(itemId)
    }
)
```

**Do not** cache coordinates into `MutableState` just to use them later (tooltips, menus): it triggers redundant callbacks every layout/scroll pass and risks backwards writes. To anchor floating content (tooltip, label) to a component, use a custom `Layout` that measures and places both children relative to each other — tracking `onGloballyPositioned` in state plus `offset` causes a one-frame lag and a second composition pass.

## Never Write Layout Results Back Into Composition-Read State

Writing to `MutableState` inside `onPlaced`/`onSizeChanged`/`onGloballyPositioned` when that state is read in Composition is a **backwards write**: first frame renders with default/zero size, a second recomposition pops the layout, and a continuously changing value loops forever. Read sizes directly in the phase that needs them (`Modifier.layout`, `drawWithCache`). Inside Layout itself, state must flow forward (write in measure, read in placement — never the reverse).

## Keep the Tree Shallow

- Do not add a wrapper `Box` only to apply `background`/`border`/`padding`/`clickable` — attach the modifier to the child.
- Do not use the `Canvas` composable only for a decorative background — use `Modifier.drawBehind` / `drawWithCache` on the existing node.

## Subcomposition and Intrinsics

- `BoxWithConstraints` / `SubcomposeLayout` defer composition to the measure pass. Avoid them for simple responsiveness (`fillMaxWidth`, `weight`, `aspectRatio`, flow layouts) and never inside lazy items (cost per recycled and prefetched item).
- When rules depend on incoming constraints, prefer `Modifier.layout { measurable, constraints -> }` or `LayoutModifierNode`.
- `IntrinsicSize.Min/Max` runs a two-pass layout: use it only when siblings must match dimensions (e.g. a divider matching adjacent text) and never chain it deeply.

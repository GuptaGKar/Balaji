# Phase Deferral for Animations and Shared Transitions

> Source: `kb://android/agents/skills/jetpack-compose/jetpack-compose-performance/references/animation`.

An animated value read in the composable body recomposes that scope on **every frame**. Read it in the latest phase that can use it.

| Animated property | Defer to | API |
|-------------------|----------|-----|
| alpha, scale, rotation, translation, color-via-layer | Draw | `Modifier.graphicsLayer { alpha = a.value }` |
| Offset | Layout | `Modifier.offset { IntOffset(x.value, 0) }` |
| Size / constraints | Layout | `Modifier.layout { m, c -> … }` or `Modifier.animateBounds` (inside `LookaheadScope`) |
| Child parameter | Whichever phase the child reads it in | Pass a lambda provider `() -> Float` |

```kotlin
// ❌ Recomposes the subtree on every tick
val size by animateDpAsState(target, label = "size")
Box(Modifier.size(size))

// ✅ Layout phase only
val width by animateIntAsState(targetPx, label = "width")
Box(Modifier.layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(p.width, p.height) { p.placeRelative(0, 0) }
})

// ✅ Lookahead bounds animation
with(lookaheadScope) { Box(Modifier.animateBounds(this, Modifier.size(finalSize))) }
```

## Lambda providers

```kotlin
@Composable fun Badge(alphaProvider: () -> Float) {
    Box(Modifier.graphicsLayer { alpha = alphaProvider() })   // read in Draw, Badge never recomposes
}
// caller: Badge(alphaProvider = { alpha.value })
```

## Shared transitions in lazy lists

`Modifier.sharedBounds` / `sharedElement` on every lazy item allocates modifiers, shared-state tracking, and snapshot records even for off-screen prefetched items, and triggers Lookahead passes. Attach them only while the item is visible:

```kotlin
var visible by remember { mutableStateOf(false) }
Box(
    Modifier
        .onVisibilityChanged(minFractionVisible = 0.1f) { visible = it }
        .then(if (visible) Modifier.sharedBounds(rememberSharedContentState(key), animatedVisibilityScope) else Modifier)
)
```

Also resolve `LocalSharedTransitionScope.current` once in the list parent and pass it down, not per item.

## Custom animated modifiers

Hold `Animatable` as a `Modifier.Node` property and launch it in `onAttach()` with the node's `coroutineScope`; never `composed { remember { Animatable } + LaunchedEffect }`. See `compose-modifier-system/references/custom-modifier-nodes.md`.

# Drawing Phase

## Drawing Modifier Hierarchy (prefer top → bottom for performance)

| Tier | API | When |
|------|-----|------|
| 1 — Cheapest | `drawBehind { }` | Simple shapes behind content, animated colors |
| 2 — Flexible | `drawWithContent { drawContent(); ... }` | Draw before AND/OR after content |
| 3 — Cached | `drawWithCache { onDrawBehind { } }` | Expensive path/stroke setup reused across frames |

## Draw Order

Parent draws first, calls `drawContent()` to delegate to children, then draws after:

```
#1 before → #2 before → content → #2 after → #1 after
```

`background` draws before content. `border` draws after content.

## `graphicsLayer` — Always Lambda for Animation

```kotlin
Modifier.graphicsLayer {
    translationX = anim.value
    alpha = anim.value
    clip = true
}
```

Lambda overload reads state in Drawing phase — avoids Composition recomposition on every animation frame.

**Also use for:** clip, rotation, scale, shadow elevation without triggering layout remeasurement.

## Coordinates

- `DrawScope` uses **pixels** — convert with `toPx()` from `Dp`
- `center`, `size` in draw scope are in pixels

## `Canvas` Composable

Alternative to draw modifiers for standalone drawing. Prefer modifiers when decorating existing content.

## `shouldAutoInvalidate`

On custom `DrawModifierNode`, set `shouldAutoInvalidate = false` when property updates don't require redraw — reduces invalidation churn.

## `CompositingStrategy`

Use `CompositingStrategy.ModulateAlpha` when animating alpha on complex content — can reduce overdraw cost. Verify BOM version availability.

## Anti-Patterns

| Pattern | Problem |
|---------|---------|
| `drawWithContent` for simple solid background | Use `drawBehind` or `background` |
| Value-based `graphicsLayer(translationX = anim.value)` | Recomposes Composition every frame |
| Drawing in `@Composable` body without modifier | Wrong phase; use draw modifier |

## Cache Drawing Allocations (`Canvas` vs `drawWithCache`)

> Source: `kb://android/agents/skills/jetpack-compose/jetpack-compose-performance/references/graphics-performance`.

- Replace a decorative `Canvas { ... }` that allocates `Path`/`Paint`/`Brush` on every draw with `Modifier.drawWithCache { onDrawBehind { ... } }` — allocations are cached and rebuilt only when size or read state changes.
- **Runtime shaders**: `remember` the `RuntimeShader` and `ShaderBrush` in composition; update size-dependent uniforms in `drawWithCache`; update per-frame uniforms (time, progress) in `onDrawBehind`.
- **`Path.rewind()` vs `reset()`**: in hot draw loops that rebuild a path of stable complexity (waveforms, charts) use `rewind()` — it clears geometry but keeps allocated buffers. Use `reset()` only when the path will not be reused soon or shrinks sharply.
- **Avoid boxed/generic collections in hot paths**: no `Pair`/`Triple`/`HashSet<Long>` for coordinates; use `androidx.collection.MutableLongSet` with `packInts`, or a `@JvmInline value class`.

## Images: `AsyncImage` vs `painterResource`

`painterResource` for a raster photo decodes **synchronously on the main thread during composition and lazy prefetch**, at full resolution, with no knowledge of the layout size (a 159 KB JPEG can become a 2760×1840 bitmap for a 160.dp box). Reserve `painterResource` for vector drawables and small icons. For photos and network/bundled raster images use Coil's `AsyncImage` (`io.coil-kt.coil3:coil-compose`): decoding happens off the main thread and is downsampled to the target size. If you must bundle thumbnails, ship pre-scaled assets.

```kotlin
AsyncImage(model = R.drawable.donut, contentDescription = null, modifier = Modifier.size(160.dp))
```

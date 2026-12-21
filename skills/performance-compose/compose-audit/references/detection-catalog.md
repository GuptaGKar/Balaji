# Detection Catalog

Canonical routing: [assets/routing-table.md](../assets/routing-table.md).

For each hit, build a `raw_signal` (`pattern_id`, `file`, `line`, `snippet`, `source_set`). Read surrounding code before promoting to a finding.

## Composition — compose-composition-core

| pattern_id | Ripgrep / review | Notes |
|---|---|---|
| COR-COMPOSITION-WRITE | `rg -n 'by remember.*MutableState' -t kotlin` then manual: assignment in `@Composable` body | Backwards-write |
| COR-UNSTABLE-PARAM | Compiler `*-classes.txt` unstable lines; or `rg -n '@Composable' -A 5` + param types with `Mutable*`/`var` classes | Cross-check reports. **Discard** standard `List`/`Set`/`Map` params when Strong Skipping is on (Kotlin ≥ 2.0.20, not disabled): they skip via `===`. Keep only when Strong Skipping is off, or a new instance is allocated every recomposition |
| COR-LAZY-NO-KEY | `rg -n 'items\s*\([^)]+\)\s*\{' -t kotlin` without `key\s*=` on same line/block | LazyColumn/Grid/Pager only — never `Column`/`Row` loops |
| COR-LAZY-NO-CONTENTTYPE | `items`/`itemsIndexed` in a lazy container without `contentType` | LazyColumn/LazyRow/lazy grids only (Pager has no `contentType`); heterogeneous item types matter most |
| COR-LAZY-INDEXOF | `rg -n '\.indexOf\(' -t kotlin` inside `items { }` | Use `itemsIndexed` |
| COR-LAZY-SELECTION-STATELIST | `rg -n 'mutableStateListOf<(String\|Int\|Long)>' -t kotlin -A 6` + `.contains(`/`.remove(` in `items { }` | Use `Set` state + `() -> Boolean` provider |
| COR-LAZY-FLOW-IN-ITEM | `rg -n 'collectAsState(WithLifecycle)?\(' -t kotlin` inside an item composable of a lazy list | Hoist above the list |
| COR-DERIVED-SIZE | `rg -n 'derivedStateOf\s*\{\s*\w+\.(size\|isEmpty\(\))' -t kotlin` | `O(1)` read — drop wrapper |
| COR-PRODUCESTATE-SNAPSHOTFLOW | `rg -n 'snapshotFlow' -t kotlin -B 4` with `produceState` wrapper for a synchronous derivation | Use `computedStateOf` (1.13+) / `derivedStateOf` |
| COR-STABILITY-ANNOTATION-OVERUSE | `rg -n 'ImmutableList\|PersistentList\|persistentListOf\|toImmutableList' -t kotlin`; `rg -n '@(Immutable\|Stable)' -t kotlin -A 8` on classes holding `List`/`Set`/`Map` | Report only when the model feeds a lazy layout with a large dataset / deep collections; leave small or non-lazy models untouched |
| COR-DERIVED-EQUAL | `rg -n 'derivedStateOf' -t kotlin -A 3` | Output same as input |
| COR-STATIC-LOCAL-VARYING | `rg -n 'staticCompositionLocalOf' -t kotlin -A 5` | Runtime-varying provider |

## Modifiers — compose-modifier-system

| pattern_id | Ripgrep / review | Notes |
|---|---|---|
| MOD-ORDER | `rg -n 'Modifier\..*padding.*\.(size|width|height)' -t kotlin` | Heuristic; confirm intent |
| MOD-DRAW-IN-COMPOSITION | Manual: expensive work before `drawLine`/`drawPath` outside lambda | Prefer `drawBehind { }` |
| MOD-NEW-MODIFIER-PER-RECOMP | `rg -nU 'items[^{]*\{[^}]*Modifier\.' -t kotlin` | Hoist modifier when stable |
| MOD-ONGLOBALLYPOSITIONED | `rg -n 'onGloballyPositioned' -t kotlin -A 5` | Prefer `onVisibilityChanged` / `onPlaced` / `onLayoutRectChanged`; extra weight if it writes `MutableState` |
| MOD-BOXWITHCONSTRAINTS-LAZY | `rg -n 'BoxWithConstraints' -t kotlin -B 6` inside lazy items | Subcomposition per item; simple sizing → standard modifiers |
| MOD-PAINTER-RESOURCE-PHOTO | `rg -n 'painterResource\(' -t kotlin -B 2` with raster drawables (`.png`/`.jpg`/`.webp`), esp. in lazy items | Use Coil `AsyncImage`; vectors/icons are fine |
| MOD-CANVAS-DECORATIVE | `rg -n 'Canvas\(' -t kotlin -A 6` used only for a background behind content | Use `drawBehind`/`drawWithCache` |

## Effects — compose-effects

| pattern_id | Ripgrep / review | Notes |
|---|---|---|
| EFF-LAUNCHED-EFFECT-UNIT | `rg -n 'LaunchedEffect\s*\(\s*Unit\s*\)' -t kotlin -A 5` | Body uses outer vars? |
| EFF-GLOBAL-SCOPE | `rg -n 'GlobalScope\.|CoroutineScope\s*\(\s*Job\s*\(\s*\)\s*\)' -t kotlin` | Inside `@Composable` or effects |
| EFF-DISPOSABLE-EMPTY-DISPOSE | `rg -nU 'DisposableEffect[\s\S]{0,200}onDispose\s*\{\s*\}' -t kotlin` | Missing cleanup, or synchronous work that belongs in `SideEffect` |
| EFF-LAUNCHED-NONSUSPEND | `rg -nU 'LaunchedEffect\([^)]*\)\s*\{[^}]{0,120}\}' -t kotlin` whose body has no suspend call | Use `SideEffect` (`SideEffect(keys)` on Compose 1.12+) |
| EFF-IMPRESSION-IN-LAZY | `rg -n 'LaunchedEffect\|DisposableEffect' -t kotlin -A 4` inside lazy items with analytics/log calls | Use `Modifier.onVisibilityChanged` with dwell |
| EFF-COLLECT-NOT-LIFECYCLE | `rg -n '\.collectAsState\s*\(' -t kotlin` in `androidMain`/`main` | Not Screen+VM case |
| EFF-RUNBLOCKING-IN-COMPOSE | `rg -n 'runBlocking\s*\{' -t kotlin` near `@Composable`/`LaunchedEffect` | ANR risk |

## Animations — compose-animations

| pattern_id | Ripgrep / review | Notes |
|---|---|---|
| ANI-STATE-IN-COMPOSITION | `rg -n 'Animatable.*\.value' -t kotlin` in `@Composable` body | Defer to graphicsLayer |
| ANI-ANIMATE-CONTENT-SIZE-MISUSE | Manual: `animateContentSize` + rapidly changing children | |
| ANI-INFINITE-TRANSITION-LEAK | `rg -n 'rememberInfiniteTransition' -t kotlin -A 8` | Off-screen without disposal |
| ANI-SIZE-OFFSET-RECOMPOSES | `rg -n 'animate(Dp\|Int\|Float)AsState' -t kotlin -A 8` then value passed to `Modifier.size/width/height/offset(` | Use `Modifier.layout`, `offset { }`, `animateBounds`, or lambda providers |
| ANI-SHARED-IN-LAZY | `rg -n 'sharedBounds\|sharedElement' -t kotlin -B 6` inside lazy items without visibility gating | Gate with `onVisibilityChanged`; resolve scope once in the parent |

## Architecture — compose-architecture

| pattern_id | Ripgrep / review | Notes |
|---|---|---|
| ARCH-STATE-FLOW-NO-LIFECYCLE | `viewModel(` / `hiltViewModel` in same file as `collectAsState()` without `WithLifecycle` | Apply disambiguator |
| ARCH-SCREEN-CONTENT-MIXED | `rg -n 'hiltViewModel|viewModel\s*\(' -t kotlin -B 2 -A 40` | VM + large UI in one composable |
| ARCH-MUTATING-UI-STATE-IN-COMPOSITION | Manual: `uiState = uiState.copy` in composable body | Event/callback only |

## Navigation — compose-navigation-nav3

| pattern_id | Ripgrep / review | Notes |
|---|---|---|
| NAV-NAV2-LEFTOVER | `rg -n 'androidx\.navigation\.compose\.NavHost' -t kotlin` | Migration candidate |
| NAV-NAV3-NO-DECORATOR | `rg -n 'NavDisplay\s*\(' -t kotlin -A 8` | Missing lifecycle decorator |
| NAV-NAVKEY-NOT-SERIALIZABLE | `rg -n ': NavKey' -t kotlin -B 3` | Missing `@Serializable` (not `@Parcelize`) |
| CMP-NAV-COMMONMAIN | `rg -n '^import androidx\.navigation3' --glob '**/commonMain/**'` | No `org.jetbrains.androidx.navigation3` artifact in commonMain deps |

## Previews & tooling — compose-previews-tooling

| pattern_id | Ripgrep / review | Notes |
|---|---|---|
| PRV-NO-PREVIEW-PARAM | `rg -l '@Composable' -t kotlin path/to/ui` vs `rg -l '@Preview'` | Public composables in ui package |
| PRV-NO-COMPILER-REPORTS | From discovery — no `reportsDestination` | Project-level |
| PRV-NO-BASELINE-PROFILE | `rg -n 'baselineprofile' settings.gradle*` | Release Android apps |

## Quality — compose-quality

| pattern_id | Ripgrep / review | Notes |
|---|---|---|
| QLT-NO-SEMANTICS | `rg -n '\.clickable' -t kotlin` without nearby `semantics`/`contentDescription` | Filter images with desc |
| QLT-MERGE-DESCENDANTS-MISSING | Manual: custom clickable Row/Column | Button-like components |
| QLT-LIVE-REGION-MISSING | Manual: loading/error `Text` without `liveRegion` | |

## Interop — compose-views-interop

| pattern_id | Ripgrep / review | Notes |
|---|---|---|
| INTEROP-ANDROIDVIEW-UPDATE-HEAVY | `rg -nU 'AndroidView\s*\([^)]*update\s*=' -t kotlin -A 15` | Allocations, `setText`, full rebuild in update |
| INTEROP-COMPOSEVIEW-WRONG-STRATEGY | `rg -n 'ComposeView' -t kotlin -B 2 -A 12` without `setViewCompositionStrategy` in Fragment/Dialog file | Default strategy in Fragment |
| INTEROP-RECYCLERVIEW-RESET-CONTENT | `rg -n 'onBindViewHolder' -t kotlin -A 20` with `setContent` | setContent per bind |
| INTEROP-VIEWPAGER2-OFFSCREEN-COMPOSE | `rg -n 'offscreenPageLimit\s*=\s*[3-9]' -t kotlin` near Compose/Fragment pages | High limit + heavy Compose pages |
| INTEROP-DIALOG-NO-LIFECYCLE-OWNER | `rg -n 'DialogFragment|BottomSheetDialog' -t kotlin -A 25` + `ComposeView` without `DisposeOnViewTreeLifecycleDestroyed` | Dialog window lifecycle |
| INTEROP-ANDROIDVIEW-UNNECESSARY | `rg -n 'AndroidView\s*\(' -t kotlin -A 8` wrapping Text/Button-like custom UI | Confirm no SDK requirement |

## CMP — compose-architecture / compose-composition-core

| pattern_id | Ripgrep / review | Notes |
|---|---|---|
| CMP-PLATFORM-API-IN-COMMON | `rg -n '^import (android\.|platform\.UIKit|java\.awt\.)' --glob '**/commonMain/**'` | critical |
| CMP-EXPECT-NO-ACTUAL | `rg -n '^expect ' --glob '**/commonMain/**'` + cross-target `actual` | |
| CMP-REMEMBER-PLATFORM-LEAK | `rg -n 'remember\s*\{' --glob '**/commonMain/**' -A 2` | Platform types |

## Docs validation (after classification)

| pattern prefix | Tool |
|----------------|------|
| `CMP-*` | context7: Compose Multiplatform / kotlinlang docs |
| Android API claims | `android docs search '<concept>'` |
| Internal heuristic only | `evidence_docs: (internal heuristic)` |

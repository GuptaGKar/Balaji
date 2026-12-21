---
name: compose-previews-tooling
description: >
  Jetpack Compose previews, tooling, and performance profiling: @Preview, @PreviewWrapper,
  @PreviewParameter, screenshot testing, Compose Compiler Reports, Composition Tracing,
  Layout Inspector, and Macrobenchmark. Trigger: when working with @Preview, @PreviewWrapper,
  @PreviewParameter, screenshot testing, Paparazzi, Roborazzi, Baseline Profiles,
  Compose Compiler Reports, Layout Inspector, Composition Tracing, or Macrobenchmark.
license: Apache-2.0
metadata:
  author: Santiago Mattiauda
  version: "1.0"
---

## Performance First

Every Compose frame runs three phases. Cost rises left-to-right; restart scope shrinks left-to-right.

| Phase | What Runs | Restart Cost | Trigger |
|-------|-----------|--------------|---------|
| Composition | Composable functions, state reads | HIGH (whole scope) | State read in composable body |
| Layout | Measure + place | MEDIUM (subtree) | State read in measure lambda |
| Drawing | Canvas commands, graphicsLayer | LOW (single node) | State read in draw/graphicsLayer lambda |

### Defer State Reads (decision tree)

Do you need the value during composition?
- YES → read as `T` (Composition phase) — accept full restart cost
- NO  → can you defer to layout/draw?
  - Layout-only?    → pass `() -> T` into `Modifier.layout`/`offset { }` lambda
  - Draw/transform? → pass `() -> T` into `Modifier.graphicsLayer { }` / `drawBehind { }` lambda

**Rule**: prefer `Modifier.offset { lambda }` over `Modifier.offset(state.value.dp)`. Lambda variant defers the read to the layout phase, skipping recomposition entirely.

### Profile-in-Release Mandate

> **CRITICAL**: Preview rendering does not reflect release performance. Do not use debug builds or previews as a performance baseline; profile a release-like, non-debuggable `profileable` or `benchmark` build on a real device. Check build optimization settings and compiler reports rather than assuming Strong Skipping is disabled in debug.

```kotlin
// ❌ WRONG: profiling debug build numbers
./gradlew assembleDebug  // measurements here are invalid

// ✅ CORRECT: always profile release or benchmark
./gradlew assembleBenchmark  // or assembleRelease with profileable=true
```

---

## Performance Toolchain

> WARNING: Do not use debug builds as a performance baseline. Profile a release-like, non-debuggable `profileable` or benchmark build; check optimization and compiler settings for the measured variant.

| Tool | Use For | When |
|------|---------|------|
| Baseline Profiles | AOT-compile critical paths (startup, scroll) | Ship in release; regenerate per release |
| Compose Compiler Reports | Detect unstable params, restartable/skippable status | Every PR; fail CI on new unstable types |
| Layout Inspector (recomposition counts) | See which composables recompose and why | When debugging excess recomposition |
| Composition Tracing | Frame-level composition timing in Android Studio | When Layout Inspector is not enough |
| Macrobenchmark | Measure startup, frame timing, jank in release | Per-release regression gate |

---

## When to Use

Use this skill when:
- Writing or configuring `@Preview` for a composable
- Sharing a custom theme across previews with a regular composable wrapper
- Creating data-driven previews with `@PreviewParameter`
- Deciding between screenshot testing libraries (Paparazzi vs Roborazzi vs instrumented)
- Enabling or interpreting Compose Compiler Reports (stability analysis)
- Adding Composition Tracing to diagnose frame-timing problems
- Setting up Layout Inspector for recomposition count debugging
- Configuring Macrobenchmark for performance regression gates

---

## CMP Applicability

> Canonical CMP rules: [`../_shared/cmp-platform.md`](../_shared/cmp-platform.md)

| Source set | Status | Notes |
|------------|--------|-------|
| `commonMain` | ⚠️ | JetBrains `@Preview` ✅; `runComposeUiTest` ✅; Paparazzi/Macrobenchmark/Layout Inspector ❌ |
| `androidMain` | ✅ | Full skill content applies; Android Studio `@Preview` + all tooling available |
| `iosMain` | ⚠️ | JetBrains `@Preview` ✅ (Fleet/IJ); Compose Hot Reload ✅; use Instruments for profiling |
| `desktopMain` | ⚠️ | JetBrains `@Preview` ✅; Compose Hot Reload ✅; use JFR/JVisualVM for profiling |
| `wasmJsMain` | ⚠️ | JetBrains `@Preview` ✅ (limited); use Chrome DevTools for profiling |

**Status legend**: ✅ fully supported · ⚠️ partial / version-gated · ❌ Android-only.

**Android-only tools** (do NOT suggest for CMP non-Android targets):
- **Paparazzi** — Android/JVM renderer only
- **Macrobenchmark** — requires Android device/emulator
- **Baseline Profiles** — AGP + Android only
- **Layout Inspector** — Android Studio only

**CMP-compatible tools**: JetBrains `@Preview` (CMP 1.5+, Fleet/IJ), Compose Hot Reload (experimental), `runComposeUiTest` (commonTest), Compose Compiler Reports (all targets), Roborazzi ⚠️ (1.7+, Android JVM runner).

See full tooling matrix: [`references/cmp-tooling-matrix.md`](references/cmp-tooling-matrix.md).

---

## Critical Patterns

### 1. Shared theme setup for previews

Use a regular composable wrapper to share theme setup across previews. `@PreviewWrapper` and `PreviewWrapperProvider` have not been confirmed in the official documentation index; do not assume they are available or required.

### 2. `@PreviewParameter` — Data-Driven Previews

`@PreviewParameter` generates one preview instance per value in the provider, covering multiple states automatically.

```kotlin
class UserStateProvider : PreviewParameterProvider<UserState> {
    override val values = sequenceOf(
        UserState.Loading,
        UserState.Success(name = "Jane Doe"),
        UserState.Error(message = "Network timeout"),
    )
}

@Preview
@Composable
fun UserCardPreview(
    @PreviewParameter(UserStateProvider::class) state: UserState
) {
    UserCard(state = state)
}
```

**Decision**: use `@PreviewParameter` for components with distinct state variants (loading/success/error). Do NOT use it for exhaustive enum coverage that would produce >10 previews — that degrades IDE performance.

### 3. Screenshot Testing — ALPHA Warning

> **ALPHA/EXPERIMENTAL — Compose Preview Screenshot Testing (official, Android Studio)**: the standalone plugin `com.android.compose.screenshot` (0.0.1-alpha16, needs `android.experimental.enableScreenshotTest=true`, `screenshotTest` source set, tasks `updateScreenshotTest`/`validateScreenshotTest`) is **deprecated** from AGP 9.5.0-alpha03 in favor of **AGP test suites**. Requires AGP 8.5+ (9.0+ for IDE integration). APIs change substantially during alpha — prefer Paparazzi or Roborazzi for production CI pipelines. Source: `android docs fetch kb://android/studio/preview/compose-screenshot-testing`.

```kotlin
// Stable alternatives (NOT alpha):
// Paparazzi: JVM-based, no emulator needed, fast CI feedback
// Roborazzi: Robolectric-based, closer to Android runtime, strong diff reports
// Shot: instrumentation-based, real Android runtime, slower
// Dropshots: instrumentation-based, in-test comparison
```

**Decision tree for screenshot library**:
```
Do you need a real Android runtime?
├── YES → Shot or Dropshots (instrumentation-based, real device/emulator)
└── NO  → Do you already use Robolectric?
          ├── YES → Roborazzi (natural fit, strong diffs)
          └── NO  → Paparazzi (fast, LayoutLib-based, simplest setup)
```

### 4. Profile-in-Release Mandate

Debug build settings can differ from release optimization and distort performance comparisons. Inspect the build configuration, Compose compiler version and options, and compiler reports for skippability; debug does not intrinsically disable Strong Skipping. Configure a release-like `benchmark` build type:

```kotlin
// build.gradle.kts — benchmark build type
buildTypes {
    create("benchmark") {
        initWith(getByName("release"))
        signingConfig = signingConfigs.getByName("debug")
        matchingFallbacks += listOf("release")
        isDebuggable = false
    }
}
```

### 5. Compose Compiler Reports

Reports show stability status of every composable's parameters. Run ONLY on release/benchmark builds.

```kotlin
// build.gradle.kts
composeCompiler {
    reportsDestination = layout.buildDirectory.dir("compose_compiler")
    metricsDestination = layout.buildDirectory.dir("compose_compiler")
}
```

Interpret the output:
- `restartable` — composable can skip if inputs unchanged (good)
- `skippable` — composable WILL skip on recomposition if stable inputs unchanged (best)
- `unstable` — composable ALWAYS recomposes (investigate)

```bash
# Generate reports
./gradlew assembleRelease

# Find new unstable types introduced in a PR (CI gate)
grep "unstable" build/compose_compiler/*-classes.txt
```

### 6. Composition Tracing — ProGuard Rule for Release

Composition Tracing inserts trace markers for Android Studio's CPU Profiler. These markers must NOT be stripped by R8 in release builds.

```proguard
# Keep composition tracing markers in release
-keep class androidx.compose.runtime.CompositionTracing { *; }
-keepclassmembers class ** {
    @androidx.compose.runtime.Composable <methods>;
}
```

Add the `runtime-tracing` artifact:

```kotlin
// libs.versions.toml
compose-runtime-tracing = { group = "androidx.compose.runtime", name = "runtime-tracing", version = "..." }
```

### 7. Layout Inspector Requirements

- Android device/emulator: **API 29+**
- Compose: **1.2+**
- Enable: `View > Tool Windows > Layout Inspector` in Android Studio

Use it to inspect:
- Recomposition counts per composable (shows which ones fire excessively)
- Semantics tree (for accessibility debugging)
- Layer hierarchy and modifier chains

---

## Pitfalls

| Pitfall | Fix | Phase Cost |
|---------|-----|------------|
| Profiling in debug build | Switch to `benchmark` or `release` build type | Numbers are meaningless |
| Duplicating theme setup across previews | Share a regular composable theme wrapper; `@PreviewWrapper` is unverified in the official docs index | Maintenance drift |
| Using `@PreviewParameter` with >10 values | Limit to meaningful state variants | IDE preview rendering degradation |
| Screenshot tests via alpha `androidx.compose.ui.test.screenshot` on CI | Use Paparazzi or Roborazzi for stable CI | API may break on alpha update |
| Composition Tracing stripped by R8 | Add ProGuard keep rule | Traces missing in profiler |
| Running Layout Inspector on API <29 | Requires API 29+ device | Inspector not available |
| Running Compiler Reports on debug build | Append `:assembleRelease` | Reports reflect unoptimized code |

---

## Code Examples

### Preview Setup with a Shared Theme Wrapper

```kotlin
@Composable
fun AppPreviewTheme(content: @Composable () -> Unit) {
    MaterialTheme { Surface(color = MaterialTheme.colorScheme.background) { content() } }
}

@Preview(showBackground = true)
@Composable
fun PrimaryButtonPreview() {
    AppPreviewTheme { PrimaryButton(text = "Confirm", onClick = {}) }
}
```

### Paparazzi Screenshot Test

```kotlin
@RunWith(JUnit4::class)
class MyButtonScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6,
    )

    @Test
    fun button_defaultState() {
        paparazzi.snapshot {
            MyButton(text = "Save", onClick = {})
        }
    }
}
```

---

## Commands

```bash
# Generate Compose Compiler Reports (release only)
./gradlew assembleRelease

# Check for unstable composables in CI
grep "unstable" app/build/compose_compiler/*-classes.txt

# Record Paparazzi baselines
./gradlew recordPaparazziDebug

# Verify Paparazzi screenshots in CI
./gradlew verifyPaparazziDebug

# Record Roborazzi baselines
./gradlew recordRoborazziDebug

# Android CLI: render previews headlessly (+ component-tree JSON), search official docs, trace
android preview list
android preview render --component-tree --output=build/previews
android docs search "Compose preview"
android profiler systemtrace
```

See [references/android-cli-workflow.md](references/android-cli-workflow.md) for verified flags.

---

## Related Skills

| Skill | Path | What It Adds |
|-------|------|--------------|
| `compose-composition-core` | `../compose-composition-core/SKILL.md` | Recomposition mechanics that previews expose |
| `compose-modifier-system` | `../compose-modifier-system/SKILL.md` | Layout/draw phase costs visible in Layout Inspector |
| `compose-effects` | `../compose-effects/SKILL.md` | Effects that run in previews (and how to stub them) |
| `compose-animations` | `../compose-animations/SKILL.md` | Animation tooling (label parameter, graphicsLayer tracing) |
| `compose-architecture` | `../compose-architecture/SKILL.md` | ViewModel-free Content composables make preview setup easier |
| `compose-navigation-nav3` | `../compose-navigation-nav3/SKILL.md` | Navigation entry previews and per-entry state |
| `compose-quality` | `../compose-quality/SKILL.md` | Accessibility assertions complement screenshot tests |

---

## Resources

| File | Covers |
|------|--------|
| [references/README.md](references/README.md) | Index of all reference files |
| [references/previews-and-parameters.md](references/previews-and-parameters.md) | @Preview, @PreviewWrapper, @PreviewParameter |
| [references/performance-profiling.md](references/performance-profiling.md) | Baseline Profiles, Compiler Reports, Macrobenchmark |
| [references/android-cli-workflow.md](references/android-cli-workflow.md) | `android preview render/list`, `android docs`, `android profiler`, `android layout/screen` |

---

## Validation

- **Validated**: 2026-12 (official docs via `android docs`; CLI flags via `android help`)
- **Target**: Kotlin 2.0.20+, Compose BOM 2026.05.xx, AGP 8.5+
- **Stable APIs**: `@Preview`, `@PreviewParameter`, `ComposeCompilerReports`, `Layout Inspector` (API 29+, Compose 1.2+), Paparazzi, Roborazzi
- **Unverified**: `@PreviewWrapper` + `PreviewWrapperProvider` — not confirmed in the official docs index; do not assume availability
- **Experimental/Alpha/Deprecated**: `com.android.compose.screenshot` plugin 0.0.1-alpha16 — deprecated from AGP 9.5.0-alpha03 in favor of AGP test suites; prefer Paparazzi/Roborazzi for CI
- **Layout Inspector**: API 29+, Compose 1.2+
- **Review cadence**: Quarterly

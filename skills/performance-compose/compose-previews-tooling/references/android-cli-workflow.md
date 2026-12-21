# Android CLI Workflow (previews, docs, profiling)

> Verified against `android` CLI 1.1.x (`android help <command>`). Flags below were read from the CLI's own help output.

## Render `@Preview` without a device or IDE

```bash
android preview list [<reference>]                       # list @Preview functions in a target
# --fqn is repeatable; omit it to render all. Output defaults to a temp dir.
# --component-tree writes bounds, names, source locations, semantics, parameters and modifiers as JSON.
# --format accepts 'text' (default) or 'json'.
android preview render [<reference>] \
  --fqn=com.example.ui.HomeScreenPreview \
  --output=build/previews \
  --component-tree \
  --format=json
android preview render --component-tree --no-image ...   # JSON only (requires --component-tree)
android preview render --daemon ...                      # persistent renderer; shuts down after 10 min idle
```

Use the component-tree JSON to assert semantics (content descriptions, roles) and modifier chains in CI without launching an emulator. Rendering a PNG is visual evidence — **look at it** before concluding a preview is correct.

## Official documentation lookup

```bash
android docs search "Compose preview multipreview"      # returns kb:// URLs
android docs fetch kb://android/develop/ui/compose/tooling/previews
```

Always prefer `android docs` over memory for API availability and versions (e.g. `android docs fetch kb://android/jetpack/androidx/versions/stable-channel` for the latest stable artifacts).

## Profiling

```bash
android profiler systemtrace   # Perfetto trace: CPU scheduling, thread slices, frame lifecycle, GPU counters
android profiler heapdump      # JVM heap dump (API 29+)
android profiler session       # list/query/terminate profiling sessions
android help profiler          # subcommands and flags
```

Profile a release-like, non-debuggable `profileable` or benchmark build. Optimization depends on the build configuration; inspect R8 settings and the Compose compiler version and options, and use compiler reports to check skippability rather than assuming debug disables Strong Skipping. Analyze traces with the `perfetto-trace-analysis` skill when available.

## Device-side UI verification

```bash
android layout --pretty                       # JSON UI tree (text, resource-id, bounds, interactions)
android screen capture --annotate -o out.png  # PNG with numbered regions; resolve with `android screen resolve`
```

Studio-connected helpers (`android studio …`): `render-compose-preview`, `version-lookup` (latest Maven artifact versions), `find-usages`.

# compose-audit evaluation coverage

Manifest: `skills/compose-audit/assets/routing-table.md` lines 8–60, 53 unique pattern IDs. Each row maps exactly one base case; line numbers refer to that manifest.

| Pattern ID | Source | Eval ID |
|---|---|---:|
| COR-COMPOSITION-WRITE | `skills/compose-audit/assets/routing-table.md:8` | 1 |
| COR-UNSTABLE-PARAM | `skills/compose-audit/assets/routing-table.md:9` | 2 |
| COR-LAZY-NO-KEY | `skills/compose-audit/assets/routing-table.md:10` | 3 |
| COR-LAZY-NO-CONTENTTYPE | `skills/compose-audit/assets/routing-table.md:11` | 4 |
| COR-LAZY-INDEXOF | `skills/compose-audit/assets/routing-table.md:12` | 5 |
| COR-LAZY-SELECTION-STATELIST | `skills/compose-audit/assets/routing-table.md:13` | 6 |
| COR-LAZY-FLOW-IN-ITEM | `skills/compose-audit/assets/routing-table.md:14` | 7 |
| COR-DERIVED-SIZE | `skills/compose-audit/assets/routing-table.md:15` | 8 |
| COR-PRODUCESTATE-SNAPSHOTFLOW | `skills/compose-audit/assets/routing-table.md:16` | 9 |
| COR-STABILITY-ANNOTATION-OVERUSE | `skills/compose-audit/assets/routing-table.md:17` | 10 |
| COR-DERIVED-EQUAL | `skills/compose-audit/assets/routing-table.md:18` | 11 |
| COR-STATIC-LOCAL-VARYING | `skills/compose-audit/assets/routing-table.md:19` | 12 |
| MOD-ORDER | `skills/compose-audit/assets/routing-table.md:20` | 13 |
| MOD-DRAW-IN-COMPOSITION | `skills/compose-audit/assets/routing-table.md:21` | 14 |
| MOD-NEW-MODIFIER-PER-RECOMP | `skills/compose-audit/assets/routing-table.md:22` | 15 |
| MOD-ONGLOBALLYPOSITIONED | `skills/compose-audit/assets/routing-table.md:23` | 16 |
| MOD-BOXWITHCONSTRAINTS-LAZY | `skills/compose-audit/assets/routing-table.md:24` | 17 |
| MOD-PAINTER-RESOURCE-PHOTO | `skills/compose-audit/assets/routing-table.md:25` | 18 |
| MOD-CANVAS-DECORATIVE | `skills/compose-audit/assets/routing-table.md:26` | 19 |
| EFF-LAUNCHED-EFFECT-UNIT | `skills/compose-audit/assets/routing-table.md:27` | 20 |
| EFF-GLOBAL-SCOPE | `skills/compose-audit/assets/routing-table.md:28` | 21 |
| EFF-DISPOSABLE-EMPTY-DISPOSE | `skills/compose-audit/assets/routing-table.md:29` | 22 |
| EFF-LAUNCHED-NONSUSPEND | `skills/compose-audit/assets/routing-table.md:30` | 23 |
| EFF-IMPRESSION-IN-LAZY | `skills/compose-audit/assets/routing-table.md:31` | 24 |
| EFF-COLLECT-NOT-LIFECYCLE | `skills/compose-audit/assets/routing-table.md:32` | 25 |
| EFF-RUNBLOCKING-IN-COMPOSE | `skills/compose-audit/assets/routing-table.md:33` | 26 |
| ANI-STATE-IN-COMPOSITION | `skills/compose-audit/assets/routing-table.md:34` | 27 |
| ANI-ANIMATE-CONTENT-SIZE-MISUSE | `skills/compose-audit/assets/routing-table.md:35` | 28 |
| ANI-INFINITE-TRANSITION-LEAK | `skills/compose-audit/assets/routing-table.md:36` | 29 |
| ANI-SIZE-OFFSET-RECOMPOSES | `skills/compose-audit/assets/routing-table.md:37` | 30 |
| ANI-SHARED-IN-LAZY | `skills/compose-audit/assets/routing-table.md:38` | 31 |
| ARCH-STATE-FLOW-NO-LIFECYCLE | `skills/compose-audit/assets/routing-table.md:39` | 32 |
| ARCH-SCREEN-CONTENT-MIXED | `skills/compose-audit/assets/routing-table.md:40` | 33 |
| ARCH-MUTATING-UI-STATE-IN-COMPOSITION | `skills/compose-audit/assets/routing-table.md:41` | 34 |
| NAV-NAV2-LEFTOVER | `skills/compose-audit/assets/routing-table.md:42` | 35 |
| NAV-NAV3-NO-DECORATOR | `skills/compose-audit/assets/routing-table.md:43` | 36 |
| NAV-NAVKEY-NOT-SERIALIZABLE | `skills/compose-audit/assets/routing-table.md:44` | 37 |
| PRV-NO-PREVIEW-PARAM | `skills/compose-audit/assets/routing-table.md:45` | 38 |
| PRV-NO-COMPILER-REPORTS | `skills/compose-audit/assets/routing-table.md:46` | 39 |
| PRV-NO-BASELINE-PROFILE | `skills/compose-audit/assets/routing-table.md:47` | 40 |
| QLT-NO-SEMANTICS | `skills/compose-audit/assets/routing-table.md:48` | 41 |
| QLT-MERGE-DESCENDANTS-MISSING | `skills/compose-audit/assets/routing-table.md:49` | 42 |
| QLT-LIVE-REGION-MISSING | `skills/compose-audit/assets/routing-table.md:50` | 43 |
| INTEROP-ANDROIDVIEW-UPDATE-HEAVY | `skills/compose-audit/assets/routing-table.md:51` | 44 |
| INTEROP-COMPOSEVIEW-WRONG-STRATEGY | `skills/compose-audit/assets/routing-table.md:52` | 45 |
| INTEROP-RECYCLERVIEW-RESET-CONTENT | `skills/compose-audit/assets/routing-table.md:53` | 46 |
| INTEROP-VIEWPAGER2-OFFSCREEN-COMPOSE | `skills/compose-audit/assets/routing-table.md:54` | 47 |
| INTEROP-DIALOG-NO-LIFECYCLE-OWNER | `skills/compose-audit/assets/routing-table.md:55` | 48 |
| INTEROP-ANDROIDVIEW-UNNECESSARY | `skills/compose-audit/assets/routing-table.md:56` | 49 |
| CMP-PLATFORM-API-IN-COMMON | `skills/compose-audit/assets/routing-table.md:57` | 50 |
| CMP-EXPECT-NO-ACTUAL | `skills/compose-audit/assets/routing-table.md:58` | 51 |
| CMP-REMEMBER-PLATFORM-LEAK | `skills/compose-audit/assets/routing-table.md:59` | 52 |
| CMP-NAV-COMMONMAIN | `skills/compose-audit/assets/routing-table.md:60` | 53 |

## Additional cases and boundaries

- 54 `negative-control-compliant`: keyed and typed items, a keyed HorizontalPager (no `contentType` parameter), private per-item flows, and a vector icon exercise documented false-positive boundaries.
- 55 `negative-control-off-topic`: Python slicing must not trigger an audit.
- 56 `eff-launched-effect-unit-informal`: informal variant of base eval 20, not an additional manifest pattern.
- Eval 2 explicitly disables Strong Skipping and uses a freshly allocated mutable model, so the unstable-parameter warning upgrade has evidence; the default is suggestion.
- Eval 16 uses state-writing visibility tracking, not the one-off measurement exception; eval 18 uses a raster photo, not a vector icon.
- Eval 25 is not a ViewModel-owning screen and collects a flow driving background polling with lifecycle-aware collection available; eval 32 is a ViewModel-owning screen, exercising the EFF/ARCH disambiguator.
- Eval 36 obtains a ViewModel in a Nav3 entry, so the missing ViewModelStore decorator affects an actual ViewModel.

## Source reconciliation

- Eval 37 follows `NAV-NAVKEY-NOT-SERIALIZABLE`: the manifest now requires `@Serializable`, matching `skills/compose-navigation-nav3/SKILL.md` and `references/nav3-core-api.md` (the former `@Parcelize` rule was incorrect).

- Evals 20 and 56 use **critical**, the manifest default at `skills/compose-audit/assets/routing-table.md:27`; the conflicting warning example for `LaunchedEffect(Unit)` was removed from `references/severity-rubric.md`.
- Explicit routing-table disambiguator exceptions are reconciled with `references/severity-rubric.md`: `MOD-ONGLOBALLYPOSITIONED` allows a suggestion for pure one-off measurement without a state write, and `INTEROP-COMPOSEVIEW-WRONG-STRATEGY` permits a justified downgrade for an Activity-only host with an explicit strategy. Evals 16 and 45 do not exercise those exceptions.

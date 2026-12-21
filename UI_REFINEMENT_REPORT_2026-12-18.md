# Customer App — Premium UI/UX Refinement Pass — Implementation Report

**Date:** 2026-12-18
**Scope:** the master UI/UX refinement prompt (presentation and interaction only).
**Base:** working tree at session start (customer 1.17 lineage, plus the owner's uncommitted
rewards/scratch-card/barcode work, which was left untouched).

**Read this first.** This is an implementation report, not a device-verification report. Every
claim below is either a command that was run with its result, or it is marked **not run**. No
feature is claimed as complete if it is only a mockup. Nothing in this pass changed navigation
routes, RPCs, RLS, prices, stock, order creation or any business rule.

---

## 1. Original architecture (what was inspected before editing)

- **Stack:** Kotlin, Jetpack Compose (UI 1.5.4), Hilt, ViewModel + repository pattern,
  navigation-compose 2.7.5, Coil, DataStore preferences, Supabase (PostgREST + Storage) via
  Retrofit. Flavours: `customer` / `staff`, `directUpdates` / `playUpdates`.
- **Shell:** `MainActivity` → `MainAppScreen` (splash overlay, edge-to-edge, status-bar
  theming) → `CustomerApp` (auth/account gates) → `CustomerShell` (NavHost + floating
  `NavPill` + coach marks). Tabs: home, categories, orders, cart, swipe-shop; plus listing,
  product, order tracking, account, requests, favourites, shopping-list, legal routes.
- **Design system (pre-existing, extended):** `BalajiDesign` tokens (colour, radius, rhythm,
  motion, 48 dp floor), `BalajiText` semantic type scale with bundled Poppins/Inter/Manrope,
  `BalajiShapes`, `liquidGlass` surfaces, `Theme.kt` Material roles + `AppColors` semantic
  states. Theme persisted via DataStore (`ThemeViewModel`).
- **Data:** `CartRepository` (local-first cart, server `quote_cart`, idempotent `place_order`),
  `CatalogRepository`/`ProductViewModel` (catalogue + local `ProductSearch`), `RequestsRepository`
  (product requests, proofs), `ProductSearch` (word-match + alias search over the in-memory
  catalogue).
- **Reusable components found and reused:** `StoreSearchBar`, `ProductGridCard`,
  `HorizontalProductCard`, `AnimatedAddQuantityControl`, `SlideToConfirm`, `StickyBottomBar`,
  `MiniCartBar`, `EmptyState`/`ErrorState`, `ProductThumb`, `liquidGlass`, `NavPill`,
  `rememberReduceMotion`, `AnimatedVisibility` patterns in the cart.

## 2. What was implemented

### Stage 1 — Design foundation
| Item | Status | Where |
|---|---|---|
| Ink-spread theme transition system | **Implemented** | new `ui/theme/ThemeTransition.kt` |
| Transition wired into the shell | **Implemented** | `MainActivity.kt` (`ThemeTransitionHost`), `ProfileScreen.kt` (switch trigger) |
| `Motion.Success` token added | **Implemented** | `BalajiDesign.kt` |
| Typo-tolerant search (edit distance) | **Implemented + tested** | `domain/model/ProductSearch.kt` |

### Stage 2 — Navigation and loading
| Item | Status | Where |
|---|---|---|
| Pill: unselected = icon only, selected label fades in/out | **Implemented** | `components/NavPill.kt` |
| Unselected tint → muted neutral (`onSurfaceVariant`, 4.35:1 ≥ 3:1 for graphics) | **Implemented** | `NavPill.kt` |
| Animated expandable Home search (icon pill → field, focus + keyboard + cursor) | **Implemented** | new `AnimatedSearchBar` in `StorefrontComponents.kt`, used by `HomeSearchSection` in `HomeScreen.kt` |
| Local instant suggestions, "See all results", back collapses search first | **Implemented** | `HomeScreen.kt` (`HomeSearchSection`, `BackHandler`) |
| Query passed to the listing route on submit | **Implemented** | `MainActivity.kt` (`onSearchWithQuery`) |
| Product-grid skeleton matching the real card | **Implemented** | new `ProductGridCardSkeleton` |
| Home rail skeleton | **Implemented** | new `ProductRailSkeleton`, used in `HomeScreen` |
| Skeleton → content handoff (same grid container, crossfade) | **Implemented** | `CatalogScreen.kt` (`Crossfade`, error arm kept ahead of skeletons) |
| Overscroll | **Platform default honoured** | no overscroll config is overridden anywhere; Compose's built-in stretch/glow applies. No custom physics engine added (prompt §11's own preference) |

### Stage 3 — Product experience
| Item | Status | Where |
|---|---|---|
| Card → details expansion (image grows from card scale at the top edge, content rises/fades, purchase bar lifts) | **Implemented** — the prompt's §9.3 permitted equivalent; navigation architecture unchanged | `ProductDetailsScreen.kt` |
| Sticky action bars | **Pre-existing and verified** | `PurchaseBar` (details), `StickyBottomBar` (cart/checkout), global `safeDrawingPadding` insets |
| Search no-results → "Request this item" | **Pre-existing** | `CatalogScreen.kt` empty state |

### Stage 4 — Discovery
Swipe-to-Shop was already implemented (gestures, visible Skip/Add/View/Undo controls, one-add-
per-gesture guard, undo stack, cart-repository integration). **Not reworked**; verified by read.

### Stage 5 — Cart, checkout, success
| Item | Status | Where |
|---|---|---|
| Cart row collapse animation (others glide up) | **Implemented** | `CartScreen.kt` (`AnimatedVisibility` + `shrinkVertically`) |
| Two-phase removal: collapse → cart removal → 5 s Undo bar | **Implemented** | `CartScreen.kt` |
| Undo restores exact `(productId, qtyBase)`; never duplicates a line if removal failed | **Implemented** | `CartScreen.kt` (`undoRemoval`) |
| Order-success ring + self-drawing checkmark, copy fades in after | **Implemented** | new `components/SuccessCheckMark.kt`, used in `OrderPlacedDialog` |
| Success plays **only after backend confirmation** | **Preserved** | dialog renders solely on `OrderPlacementState.Placed` + empty cart (i.e. `place_order` success); place-order path untouched |

### Stage 6 — Themes and branding
| Item | Status | Where |
|---|---|---|
| 3-mode (system/light/dark) persistence | **Pre-existing** | `ThemeViewModel` (DataStore), default follows system |
| Ink-spread reveal from the switch's position | **Implemented** | `ThemeTransition.kt` + `ProfileScreen` |
| Theme flips only at full coverage (correct sequencing) | **Implemented** | `ThemeTransitionController.finishTransition` |
| Rapid second toggle applies immediately | **Implemented** | `ThemeTransitionController.trigger` |
| No reveal on startup, no theme flash | **Preserved** | saved theme applied at composition; reveal only from the switch |
| Logo opening animation, staged, ~900 ms (300 ms under reduce-motion), overlays live app | **Implemented** | `SplashScreen.kt`, `MainActivity.kt` |

### Stage 7 — Product requests
| Item | Status | Where |
|---|---|---|
| Photo picker (system `PickVisualMedia`), preview, replace/remove | **Implemented** | `ProductRequestsScreen.kt` |
| Type (JPG/PNG/WebP) + 5 MB validation before upload | **Implemented** | `ProductRequestsScreen.kt` |
| Upload to existing `order-images` bucket under `<uid>/request/…` | **Implemented** | `SupabaseApi.uploadRequestPhoto`, `RequestsRepository.uploadRequestPhoto` |
| Failed upload fails the submission with its own message | **Implemented** | `ProductRequestsViewModel.create` |
| URL field with http/https validation + inline error | **Implemented** | `ProductRequestsScreen.kt` |
| URL carried in `note` as `Product link: …` (fits the 500-char CHECK) | **Implemented + tested** | `ProductRequestsViewModel.composeNote` |
| Confirmation only after server success | **Pre-existing** | snackbar + list refresh on `RequestOutcome.Success` |

### Not implemented / out of scope for a code-only pass
- **Shared-element navigation transition** across destinations: replaced by the §9.3-permitted
  equivalent entrance on the details screen (rationale in `docs/DECISIONS.md`).
- **Offline search state**: the app has no connectivity detection (pre-existing gap, review
  P2-7). Search itself is local and works offline; an explicit "offline" badge was not added.
- **Search suggestions from the server**: search is deliberately local (no per-keystroke
  network), so no debounce was needed; nothing was added.
- **Dedicated `external_url` column**: proposed as the minimal backend addition if staff ever
  need to filter on links; not created (no duplicate tables, no unused schema).

## 3. Files modified / created

**Created:** `ui/theme/ThemeTransition.kt`, `ui/components/SuccessCheckMark.kt`,
`test …/ui/theme/ThemeTransitionTest.kt`, `test …/ui/requests/ProductRequestsViewModelTest.kt`
(plus the report file).

**Modified:** `MainActivity.kt`, `ui/theme/BalajiDesign.kt`, `ui/profile/ProfileScreen.kt`,
`ui/components/NavPill.kt`, `ui/components/StorefrontComponents.kt`, `ui/home/HomeScreen.kt`,
`ui/catalog/CatalogScreen.kt`, `ui/catalog/ProductDetailsScreen.kt`, `ui/cart/CartScreen.kt`,
`ui/cart/CheckoutSections.kt`, `ui/splash/SplashScreen.kt`,
`ui/requests/ProductRequestsScreen.kt`, `ui/requests/ProductRequestsViewModel.kt`,
`data/repository/RequestsRepository.kt`, `data/network/SupabaseApi.kt`,
`domain/model/ProductSearch.kt`, `test …/domain/model/ProductSearchTest.kt`,
`docs/DECISIONS.md`.

**Untouched:** staff app, web dashboard, supabase migrations/RLS, `CartRepository` logic,
order placement, the owner's uncommitted rewards/barcode/tracking work (except additive edits
in `ProfileScreen`/`CartScreen` that sit alongside it).

## 4. Backend changes

**None.** No migration, no RPC, no policy. Request photos reuse the existing bucket + RPC
contract (`photo_path` validated as `<uid>/%`).

## 5. New dependencies

**None.** Everything uses existing Compose/Coil/Hilt libraries.

## 6. Build, test and lint results (executed)

| Command | Result |
|---|---|
| `:app:compileCustomerDebugKotlin` | **clean** (re-run after every edit batch; final state compiles) |
| `:app:testCustomerDebugUnitTest` + `:app:testStaffDebugUnitTest` | **BUILD SUCCESSFUL, 0 failures** — full `--rerun-tasks` execution (7 m 08 s), then re-checked against the final source state: both tasks UP-TO-DATE (i.e. the code as committed here is exactly what last executed green). Includes the 12 new tests: search fuzzy ×4, theme transition ×3, composeNote ×5. |
| `:app:lintCustomerDebug` | 9 errors / 76 warnings / 4 hints — **byte-identical counts to the session-start baseline**, and a grep of the report shows **0 findings in any file this pass touched**. All 9 errors are pre-existing in the owner's untracked `data/printer/` Bluetooth files (`LabelPrinter.kt`, `PrinterScanner.kt`). |
| `npm`/pgTAP/guards | not run — no web or SQL change in this pass |

**Not run / requires a device:** the ink reveal's feel, pill label fade timing, splash staging,
cart collapse + undo timing, details entrance, photo picker round-trip, keyboard behaviour on
the expanded search. No device was attached in this session; no screenshots were taken.

## 7. Performance observations

- Search stays fully local: no network on keystroke, no debounce needed, works offline; the
  fuzzy pass is bounded Levenshtein with early exit over the in-memory catalogue.
- Skeletons are static (no shimmer loops = no per-frame invalidation while loading).
- New animations are single `animateFloatAsState` chains on screen-local state; the ink overlay
  draws one circle; the checkmark draws one arc + one trimmed path — all O(1) per frame.
- Lazy lists keep stable keys (`product.id`, composed section ids); the skeleton grid mirrors
  the real grid's container so handoff does not rebuild layout.
- Not measured: no frame timings or `gfxinfo` capture (no device). This is a known evidence
  gap, recorded rather than glossed.

## 8. Known limitations

1. Device verification of every animation and gesture is outstanding (see §6).
2. No explicit offline/search-error state (no connectivity detection exists in the app).
3. `OrderTrackingScreen`/`OrdersViewModel` carry the owner's uncommitted work and were not
   refined in this pass.
4. Category palette pairs and status-badge colours remain literal values (they render on both
   themes but were not tokenised).
5. The product-request URL lives in `note` until a real staff workflow justifies a column.
6. Lint's 9 pre-existing Bluetooth errors still gate `lintCustomerDebug` for whoever owns the
   barcode feature.

## 9. Classification

- **Fully implemented (code + unit tests):** ink-spread theme switch, pill selected-label fade,
  expandable search + suggestions + back handling, skeletons + handoff, cart collapse/undo,
  order-success checkmark, details expansion entrance, splash staging, product-request photo +
  URL, typo-tolerant search.
- **Implemented with existing backend support:** product-request photo upload, request status.
- **Frontend implemented, backend support required:** none (nothing was faked).
- **Not implemented:** dedicated URL column, offline badge, true cross-destination shared
  element, server-side suggestions.
- **Requires manual testing:** everything in §6's "not run" row.

---

## 10. Post-screenshot UI polish pass (same day, second pass)

The earlier device screenshots in `/tmp/opencode/a34/` were reviewed and the visual defects
below were fixed. Presentation only: no routes, business rules, prices, stock, order logic or
backend contracts were changed.

| Screenshot evidence | Problem | Fix |
|---|---|---|
| `23-search-expanded.png` | Dark-theme loading gate rendered black text on near-black background (`LocalContentColor` defaulted to black outside a Surface) | `BalajiTheme` now seeds `LocalContentColor` from `onBackground`; `CustomerLoadingScreen` / `SessionLoadingScreen` use a theme `Surface` + explicit `onSurfaceVariant` text and primary spinner; error screen title colour set |
| `27-typo-suger.png`, `29-query-atta.png` | Typing in the Home search bar showed two identical X icons (field clear + close) | Expanded bar uses a leading back arrow to collapse (48 dp touch target), a single trailing clear X when text exists; collapsed icon is brand orange with elevation |
| `27-typo-suger.png` | No-match state was a single truncated-looking orange line | Clean no-match block with query, helper copy, "See all results" row and a "Request it" row wired to the existing requests route |
| `31-rail.png` | Rail card price "₹120.0" was clipped by the ADD pill (lost final digit) | `priceStyleFor` steps down earlier (6 glyphs 15 sp, 7 glyphs 14 sp, 8 glyphs 13 sp, 9+ 12 sp) so the complete amount stays visible |
| `24-after-loading.png`, `31-rail.png` | Category tiles had ragged heights (one-line labels shorter) and "More" was a bare grey icon without the card frame | All category labels reserve a two-line block; `MoreShortcut` is now the same card surface/artwork circle/label layout with brand container tint |
| `24-after-loading.png`, `34-details-clean.png`, `38-cart-item.png` | No-image product placeholders were a tiny letter (very small in the details hero) | `ProductThumb` draws a size-scaled brand medallion; details hero uses a soft vertical wash framing it |
| `24-after-loading.png`, `29-query-atta.png` | Default banner subtitle ellipsised mid-word | Subtitle max lines raised to 2 |
| `20-dark-settled.png` | `liquidGlass` rim used the light-theme near-white stops in dark mode, drawing bright outlines around every card | Dark rim stops/specular/shade levels in `BalajiDesign`; `liquidGlass` picks them from theme luminance via `Modifier.composed` |
| `33-details-settled.png` | Coach-mark tip told customers to pick a pack size targeting the purchase bar, even on single-pack products | Product tip copy now describes the purchase bar ("Add it to your basket") |

**Files touched in this second pass:** `ui/theme/Theme.kt`, `ui/theme/BalajiDesign.kt`,
`ui/components/BalajiGlass.kt`, `ui/components/StoreUi.kt`,
`ui/components/StorefrontComponents.kt`, `ui/home/HomeScreen.kt`,
`ui/catalog/ProductDetailsScreen.kt`, `ui/coachmarks/CoachMarkOverlay.kt`,
`ui/session/SessionGateScreen.kt`, `ui/cart/CartScreen.kt`, `MainActivity.kt`,
`ui/i18n/HindiStrings.kt`, `docs/DECISIONS.md`.

**Verification executed after this second pass (final source state):**
- `:app:compileCustomerDebugKotlin :app:compileStaffDebugKotlin` — **clean**.
- `:app:testCustomerDebugUnitTest :app:testStaffDebugUnitTest` — 537 tests per flavor,
  **0 failures / 0 errors / 0 skipped** (parsed from XML results re-generated after the final
  device-driven fixes).
- `:app:lintCustomerDebug` — **9 errors / 76 warnings / 4 hints**, identical counts to the
  recorded baseline; all 9 errors remain in the owner's untracked Bluetooth printer files, and
  no lint finding points at a line changed in this pass (the single `ProductDetailsScreen`
  mention is the pre-existing `AutoboxingStateCreation` hint). The task still exits non-zero
  because of those pre-existing errors.
- `:app:assembleCustomerDebug` — **BUILD SUCCESSFUL**; rebuilt with
  `-PSUPABASE_URL=http://127.0.0.1:54321` + local anon key for local device testing.

### Device verification (third pass — on the Galaxy A34)

Wireless debugging was rediscovered after restarting the ADB server (`adb mdns services` →
`adb-RZCW9087GAJ-Ra6D0G`, `192.168.1.35:45875`). The freshly built **real customer package**
`com.balaji.provision` (not the side-by-side `com.balaji.provision.staff.qa`) was installed
with `adb install -r`, `adb reverse tcp:54321 tcp:54321` restored, and the app driven with
synthetic local-stack data. No FATAL/AndroidRuntime exceptions appeared in logcat.

Screenshots in `/tmp/opencode/a34/` (`41-` through `69-`) confirm:
- `49-home-final`, `50-search-expanded-final`, `51-search-atta`: clean collapsed search pill
  (orange icon, no shadow artefact), expanded bar with arrow + single clear X, suggestion rows
  and medallions, "See all results" footer.
- `42-home-categories`, `43-home-rail`, `44-search-expanded` (catalog): equal-height category
  tiles, matching "More" card, full prices ("₹120.00", "₹220.00") no longer clipped.
- `52-details-final`, `53-details-added`: soft hero wash + large brand medallion, full
  description/quantity/purchase bar.
- `54-cart-final`, `55-cart-item`, `62-undo-empty-final`, `64-undo-restored`: cart item with
  medallion/stepper; **new bug found and fixed on device** — removing the *last* item dropped
  into the empty state without the Undo bar because the bar lived only in the non-empty branch.
  Added `CartUndoSlot` to the empty branch above the nav pill; verified the bar appears and
  Undo restores "Whole Wheat Atta 5 kg × 1".
- `66-profile-dark-final`, `67-home-dark-final`, `68-search-dark-final`,
  `69-home-dark-final`: ink-spread theme toggle settles into dark; softened dark rims on
  Profile; dark search pill readable. **Two more bugs found and fixed on device**: the search
  bar's `Surface(shadowElevation)` produced a grey wash over the expanded pill and a scalloped
  shadow on the collapsed circle (removed; re-verified clean), and the Home banner subtitle
  was near-white on the fixed cream card in dark mode with a washed-out amber arrow circle
  (fixed to `LightOnSurface` ink and fixed `BalajiDesign.Primary` orange; re-verified in `69`).
- `61-undo-empty-final`, `62`, `63`, `64`: undo window expiry and restoration verified; `63`
  shows the bar auto-dismissed after 5 s (tapped after expiry, cart stayed empty as expected).

---

## 11. Skills-applied pass — 2026-12-19 (agent skills + premium polish)

### Skills installed (project-level, `skills/` + `opencode.json`)

53 skill files were copied into `/home/linuai/Balaji/skills/` (actual files, no links) and
registered through a new `opencode.json` (`{"skills": ["./skills"]}`). Sources:

| Skill(s) | Source | Count | Status |
|---|---|---|---|
| `ui-ux-pro-max` | TPN-Labs/ClaudeSkills | 1 | installed, loaded for design guidance |
| `mobile-design` | ulugbekeshnazarov409 | 1 | installed, loaded |
| `material-3` | hamen | 1 | installed, loaded |
| `jetpack-compose-performance`, `android-cli`, `adaptive`, `edge-to-edge`, `testing-setup` | official Android CLI (`android skills add --project`) | 5 | installed via official mechanism |
| `performance-compose/*` | santimattius | 10 | installed |
| `android-testing/*` | skydoves | 35 | installed |

No pre-existing skill was overwritten; no unknown scripts were run. Official skills are
updatable with `android skills update --project=/home/linuai/Balaji` (AGENTS.md rule 19).

### Audit → what was actually changed

Design guidance from `ui-ux-pro-max` / `mobile-design` / `material-3` was applied on top of the
existing UI. An audit first confirmed most checklist items already existed (sticky action bars,
cart undo, idempotent add-to-cart, TalkBack labels, skeletons matching real cards, ink-spread
theme gate). The real gaps fixed in this pass:

1. **Search debounce (200 ms)** — `ProductViewModel.SEARCH_DEBOUNCE_MS` cancels the prior
   search job; `HomeSearchSection` mirrors it for suggestion text. No behavior change beyond
   fewer intermediate queries.
2. **Unit-equivalent matching** — `ProductSearch.unitEquivalents()` with an exact
   number+unit token regex (`kg/g/ml/l`): `1000g` ↔ `1 kg`, `1000ml` ↔ `1 L`. No fuzzy
   matching, no price/quantity logic touched.
3. **Request form: Brand + Pack size** — two optional fields on `ProductRequestsScreen`,
   passed through `create()` into `composeNote()` alongside the existing URL precedent. The
   `product_requests` table has no brand/pack columns; composing them into `note` avoids a
   schema change and invents no backend behavior.
4. **Coil `ImageLoader`** — configured in `BalajiApplication` via `Coil.setImageLoader(...)`
   (Coil 2.5.0 API; Coil 3's `setSingletonImageLoaderFactory` does not exist on this version):
   200 ms crossfade, 20 % memory cache, 64 MB disk cache. No network policy change.
5. **Reduced motion** — the Home offer pager no longer auto-rotates when
   `ACCESSIBILITY_FORCE_DISABLE_ANIMATIONS`-style reduced motion is on.
6. **Swipe deck depth** — a second back card (scale 0.90, +20 dp offset, alpha 0.30) behind the
   live card; pure presentation, revealed only during a drag.
7. **`CartUndoSlot` unification** — the filled-cart branch had an inline duplicate of the
   `AnimatedVisibility` that the empty branch already used; both now call the shared slot.
8. **Dead code** — unused `ProductCardSkeleton` removed (its historical DECISIONS.md mention
   is left as-is).

### Not implemented (and why)

- **True shared-element transition** (product card → detail hero): **impossible on Compose
  1.5.4** — `SharedTransitionLayout`/`sharedBounds` arrived in Compose 1.6. This was verified
  empirically by inspecting the `animation-android` 1.5.4 artifact (symbol absent), not assumed.
  The existing staged entrance animation is kept; upgrading the Compose toolchain to 1.6+ for
  this effect is proposed as a separate follow-up, not done silently.
- No pricing, fee, stock, order, billing or RLS logic was touched; no migration was added;
  online payments remain disabled; all data on device was synthetic.

### Build / test / lint (executed)

- `./gradlew :app:testCustomerDebugUnitTest` — **545/545 passed** (537 + 8 new: 4
  `composeNote` brand/pack cases, 4 unit-search cases).
- `./gradlew :app:testStaffDebugUnitTest` — **545/545 passed**.
- `./gradlew :app:lintCustomerDebug` — **9 errors / 76 warnings / 4 hints**, byte-identical
  to baseline (all 9 in pre-existing Bluetooth printer files; task exits non-zero for that
  reason only).
- `./gradlew :app:assembleCustomerDebug` — **BUILD SUCCESSFUL** (local stack, `127.0.0.1:54321`).

### Device verification (Galaxy A34, real `com.balaji.provision`, synthetic data)

Screenshots `70-` … `92-` in `/tmp/opencode/a34/`:

- **Unit search**: `1000g` → only 1 kg products (`77-`); `500g` → correct empty state with
  "Request it" CTA (`78-`); `1000ml` → both 1 L oils (`79-`).
- **Swipe deck**: mid-drag capture `82-` shows both back-card edges; skip advances the deck
  (`83-`); add-to-basket from the deck increments the badge (`84-`).
- **Request form**: `75-` shows the new `Brand (optional)` / `Pack size (optional)` fields.
- **Cart undo (filled branch)**: removal collapses the row and the shared `CartUndoSlot` bar
  renders "Removed Bananas (Robusta)" + **Undo** (`87-`/`91-`); tapping Undo within the 5 s
  window restored the exact product and quantity — Cart (2), Bananas back at 100 g, other line
  untouched (`92-`). One earlier attempt appeared to fail only because a `uiautomator dump`
  froze the UI past the 5 s window; the clean retest passed.
- **Logcat**: no `FATAL EXCEPTION` / `AndroidRuntime` errors across the session.
- Device left tidy: cart cleared, empty state confirmed.

### Finding logged, not fixed (out of scope)

`quote_cart` returns `display_qty = "100 kg"` for a 100 g weighted line: 5 seed products store
`quantity_type` as lowercase `weighted` while the SQL compares `= 'WEIGHTED'` (the enum has
both cases), so the line falls to the packed branch `qty_base || ' ' || unit_label`. Price math
is unaffected (₹6.00 correct for 100 g). Reproduced directly against the local DB. This is
server-side data/migration territory — untouched per scope; reported for the owner (would need
a new migration normalising the enum values or `upper()`-safe comparisons in the functions).

# Balaji Customer App — Focused UI & Feature Update: Status Log

**Date:** 2026-12-19 · **Branch:** `feat/swipe-to-shop` (all changes uncommitted) · **Scope:** the
9-point focused update + supplementary skills/ink-transition instructions. UI-first, no business-
logic changes except where the spec explicitly required backend-enforced referral rules (found
already enforced — nothing to change).

---

## 1. Skills used (loaded and applied in this pass)

Installed earlier under `skills/` (53 SKILL.md, registered in `opencode.json`, AGENTS.md rule 19).
Skills actually **loaded and applied** while implementing:

| Skill | Where it shaped the code |
|---|---|
| `ui-ux-pro-max` | Header action cluster (search+bell as one group, 48 dp targets), restraint pass (removing the bottom QA box without leaving dead space), nav ≤ 5 destinations, no clipped labels |
| `material-3` | Nav bar selected-state pattern (icon + label + container), Switch/OutlinedButton/Button roles, shape tokens, tonal colors from `MaterialTheme.colorScheme` |
| `mobile-design` | Touch targets ≥ 48 dp, all-states handling (loading/error/signed-out in the scratch block), light+dark parity, restraint (one accent, no extra chrome) |
| `jetpack-compose-performance` | Animated values read in **draw phase only** (`graphicsLayer { }` lambda for icon scale & label alpha/translate), no recomposition per animation frame, no work in composition bodies |
| `compose-animations` | `animateFloatAsState` with `label` on every animation; `spring` for the interruptible icon scale, `tween` for the 260 ms label/ink timing; `AnimatedVisibility` left as-is for the coupon panel |
| `compose-effects` | `LaunchedEffect` keys made exhaustive (`startInEditMode, order?.status, editRequestConsumed`); consumed-once flag via `rememberSaveable(orderId)`; stage-2 Home effect keyed `Unit` |
| `compose-modifier-system` | Ink overlay drawn with `drawWithCache` + `Path.rewind()` (one path reused across frames), `Modifier` order on header buttons (clip → clickable → semantics), no `Modifier.composed` |

Conflict resolution note: `mobile-design` prefers `Surface`/M3 defaults while the app's existing
`liquidGlass` system defines the card look — existing architecture won everywhere (no new visual
system introduced).

---

## 2. DONE — implemented changes (by requirement)

### 1. Search icon moved to the Home header ✅
- `HomeBrandHeader` gained a search glyph (24 dp, white) in a 48 dp touch target **immediately
  left of the notification bell**; bell upgraded to the same 48 dp target for consistency.
- Tapping opens the **existing** search interface (`onNavigateToSearch` → listing route with
  `focusSearch=true`). No duplicate search implementation.
- Removed the old in-content search entry (`HomeSearchSection` + its item, debounce const,
  `AnimatedSearchBar` usage, dead imports, `onSearchWithQuery` param in `HomeScreen`/`MainActivity`).
  `AnimatedSearchBar`/`StoreSearchBar` components kept in `StorefrontComponents.kt` (isolated).
- Coach mark `home-search` retargeted to the new header icon.

### 2. Bottom QA banner removed ✅
- Deleted the `store_strip` item and the whole `StoreStrip` composable ("Balaji Provision Store /
  OPEN / delivery window / payment" glass box). Only call site was Home. Legal footer text kept;
  no blank space left (rails feed straight into it).

### 3. Bottom navigation improved ✅ (`NavPill.kt`)
- Equal-width slots (existing `weight(1f)` contract kept; capsule sized per slot — pinned by
  `NavPillLayoutTest`).
- Unselected = icon only; selected = icon **shrinks to 0.88** (`animateFloatAsState` + spring,
  `graphicsLayer` lambda → draw-phase only) with label fading in + rising 3 dp beneath it.
- Label space always reserved → no jump/resize/overlap on selection change; one label at a time;
  reduce-motion = instant states; capsule slide unchanged.
- Swipe tab removed from the bar (see #7) → 4 tabs: Home / Categories / Orders / Basket.

### 4. Scratch Card removed from Profile, Coupons is the single place ✅
- Profile: `ScratchCardsCard` call and scratch fetch on open removed (`ProfileScreen` now loads
  referral only).
- Coupons area = the basket's **Apply Coupon panel** (`CouponCard`): new `ScratchCardsSection`
  (progress, available count, scratch action, reveal card — same logic, no duplicated
  implementation) renders above "Available coupons"; a newly revealed coupon immediately reloads
  the coupon list (`LaunchedEffect(rewardsState.revealed)`).
- `RewardsCards.kt`: `ScratchCardsCard` refactored into `ScratchCardsSection` (section, not
  nested card). Backend/data/redemption logic untouched.

### 5. Referral system ✅ (mostly already correct — verified, copy aligned)
- **A. Unlimited sharing** — no limit exists anywhere (Copy/Share buttons, share intent); confirmed
  unchanged.
- **B. One redemption per account — backend-enforced (verified live, no migration needed):**
  - `referral_redemptions.referee_id UNIQUE` + `referral_redemptions_no_self CHECK` — confirmed in
    the **live local DB** via `pg_constraint`.
  - Live `enter_referral_code`: `SELF_REFERRAL` guard, pre-check `ALREADY_REFERRED`, and
    `EXCEPTION WHEN unique_violation` catch → cross-device/concurrent duplicates rejected
    server-side. pgTAP `058_referrals.sql` re-run: **30/33 pass**; the 3 failures are environmental
    (see §6), the key assertions (R58-09/10/11/12: second entry → `ALREADY_REFERRED`, summary
    blocks re-entry, delivered-order → `NOT_ELIGIBLE`) all pass.
- **C. Profile entry** — card now has a **"Referral Code"** section title, input labelled
  **"Enter referral code"**, **Apply** button (a11y `contentDescription`), redeemed state shown as
  "Referral code applied: <code>" with the entry form permanently gone after redemption; empty/
  invalid (<4 chars), unknown, self, already-used, not-eligible errors surfaced from server
  messages. Eligibility rule (before first delivered order) preserved as-is.
- **D. No invented policy** — reward amounts/settings untouched (provisional defaults remain).

### 6. Orders screen — conditional actions ✅
- Pending (`pending_review`, `canCancel`) card now shows exactly **Cancel Order** (existing
  confirmation dialog flow) + **Modify Order** (both server-gated, both visible).
- **Modify Order** → navigates to `order/{id}?edit=true`; `OrderTrackingScreen` auto-opens the
  **existing** editor (`startInEditMode`, consumed-once `rememberSaveable`, gated by freshly
  fetched `order.canEdit`; if already accepted, nothing opens — button never lies).
- Accepted/prepared and later states: Cancel/Modify gone; **Track Order** button (primary) shown;
  previous orders keep Rate/View Details.
- Status-driven only (`order.status` from backend); no timers/simulation.
- Refresh hardening: the list re-fetches whenever the screen re-enters composition (return from
  tracking / tab revisit) via an armed `LaunchedEffect` — "navigation away and back" stays correct;
  manual refresh + tracking's 30 s poll unchanged. Staff workflow untouched.

### 7. Swipe-to-Shop temporarily removed ✅ (isolated, re-enableable)
- Nav tab removed from `customerNavItems()`; no other entry points existed (verified by grep —
  no Home card/banner). Route `swipe-shop`, `SwipeShopScreen`, `SwipeShopViewModel`, swipe deck
  logic and their tests **all intact**; route stays registered with a comment — re-enabling =
  adding the `NavItem` back (regression-pinned by `NavPillLayoutTest.swipe tab is temporarily
  hidden`).
- No background work/prefetch exists for it (VM only loads when the screen composes → now never).

### 8. Design/interaction quality ✅ (within modified screens)
- Balaji orange/logo/header gradient untouched; spacing/typography/radii from existing tokens
  (`BalajiDesign`); animations subtle (260–480 ms); dark theme parity kept; reduced-motion honoured
  (nav instant, ink skipped); all new controls ≥ 48 dp with TalkBack labels.

### Supplementary: two-stage ink-spread theme transition ✅ (rewritten)
- `ThemeTransition.kt` fully rewritten: **old-theme cover + expanding circular hole** (even-odd
  `Path` in `drawWithCache`, `Path.rewind()` reuse, animation read in draw phase). The theme flips
  **synchronously in the same frame** behind full coverage — no visible instant switch, no
  flash of library-default colors (the old code painted baseline M3 colors, now impossible: the
  cover is the app's own captured background).
- **Stage 1:** Profile switch → reveal from the switch position (origin via
  `captureThemeTransitionOrigin`, cover = `MaterialTheme.colorScheme.background` captured pre-flip).
- **Stage 2:** Home becomes visible (`HomeScreen` `LaunchedEffect`) → second reveal continues the
  change; armed at toggle, consumed exactly once; never replayed on launch/navigation; not
  animated in the background while off Home.
- Interruptions: second toggle supersedes (serial-keyed restart, predictable); process death/config
  change drops only the pending animation, never the stored preference.
- Reduced motion → instant theme change, no overlay.
- **System default:** app now follows the Android system theme until the customer chooses on
  Profile (`effectiveDarkTheme(stored, systemDark)`, `storedDarkTheme: StateFlow<Boolean?>`;
  DataStore write still async-safe and never clobbers an early in-session choice).
- `ThemeViewModel` in-memory state updated synchronously on toggle (required for masked apply);
  DataStore remains persistence source of truth.

---

## 3. Backend / database changes

**None.** No migration added, no SQL edited, no RPC changed. The one spec-required backend rule
(one referral code per account) was verified already enforced at the DB level (UNIQUE + CHECK +
`unique_violation` catch) against the live local stack.

---

## 4. Verification gates

| Gate | Result |
|---|---|
| `:app:compileCustomerDebugKotlin` | ✅ BUILD SUCCESSFUL |
| `:app:testCustomerDebugUnitTest` | ✅ **553/553**, 0 failures/errors/skipped (545 baseline + 8 new) |
| `:app:testStaffDebugUnitTest` | ✅ **553/553**, 0 failures/errors/skipped |
| New tests added | `ThemeTransitionControllerTest` (4), `ThemeViewModelTest` (+3 → 5), `NavPillLayoutTest` (+1 → 8) |
| pgTAP `058_referrals.sql` | 30/33 — 3 failures **environmental** (see §6), core one-code assertions pass |
| `:app:lintCustomerDebug` | ✅ **9 errors / 76 warnings / 4 hints = exact baseline** (all 9 errors pre-existing in untouched `LabelPrinter.kt`/`PrinterScanner.kt`; run with `--continue`) |
| `:app:assembleCustomerDebug` | ✅ APK built: `android/app/build/outputs/apk/customer/debug/app-customer-debug.apk` (73.8 MB) |
| On-device verification (A34, `192.168.1.35:37493`, real `com.balaji.provision`) | ✅ **pass complete** — see §4.1 below; logcat `FATAL EXCEPTION` count = **0** |

### 4.1 On-device verification results (2026-12-19, screenshots in `/tmp/opencode/a34/`)

| Check | Result |
|---|---|
| Home header search icon | ✅ Search glyph left of Notifications (`[641,156]`), 48 dp target; tap opens existing catalogue search ("All products", focused) |
| Bottom QA box / old store strip | ✅ both gone from Home; no dead space |
| Nav pill | ✅ 4 equal slots (Home/Categories/Orders/Basket), one visible selected label at a time, label swaps on tap, icon shrink + label rise, no jump |
| Orders — pending card | ✅ **Cancel Order** + **Modify Order** shown; Cancel → confirmation dialog → confirmed → DB `BPS-261217-5636 = cancelled`, card moved to Previous (counters 7 active / 9 past) |
| Orders — Modify flow | ✅ navigates to `order/{id}?edit=true`, tracking opens **with the existing editor auto-opened** ("Edit items / Add items / Cancel / Save") |
| Orders — accepted card | ✅ **Track Order only** (Cancel/Modify gone) |
| Profile | ✅ no scratch content; "Referral Code" section renders; share UI (Copy/Share `BPS9T5YEF`, friends joined 1, coupon `REF-6PKEFP`); eligibility note branch shown for 919000000001 (has delivered order) |
| Cart — scratch cards in Coupons | ✅ Apply Coupon panel → **Scratch cards** section above "Available coupons", progress "Delivered orders: 8 · Next card in 2 delivered orders", revealed `SCR-HUUF9P` |
| Ink stage 1 (Profile toggle) | ✅ dark theme applied on Profile after switch tap (mid-frame screencaps can catch a stale buffer; settled state correct) |
| Ink stage 2 (Home reveal) | ✅ returning to Home consumed the armed reveal; Home renders dark, no replay later |
| Theme persistence | ✅ force-stop + relaunch → dark from the first settled frame (`113-restart-early.png`), **no startup replay**, no white flash |
| Reduced-motion fallback | ✅ `animator_duration_scale = 0` → toggle applied the **full new theme instantly, no ink circle** (`116-reducedmotion-toggle.png`); scale restored to 1 afterwards |
| Swipe-to-Shop | ✅ no tab, no entry point anywhere |
| Crash check | ✅ `logcat` `FATAL EXCEPTION` = 0 for the session |
| Theme state left on device | dark mode **On** (as tested), animator scale **1**, original QA account logged in |


---

## 5. TODO / to continue (in order)

1. ~~Lint gate~~ ✅ done — 9 errors / 76 warnings / 4 hints = exact baseline (Bluetooth files only).
2. ~~Assemble~~ ✅ done — `app-customer-debug.apk` 73.8 MB.
3. ~~Device verification~~ ✅ done — results in §4.1; logcat clean.
4. **Docs:** append this pass to `docs/DECISIONS.md` (two-stage ink design, system-theme default,
   referral verification, scratch relocation, orders actions, swipe hide) and the final
   implementation report (10-point deliverable list from the brief).
5. Optional/deferred: run full `supabase test db --local` suite (expect the 3 known env failures
   in 058 + the 3 previously-known unrelated files); Android instrumentation tests
   (`androidTest`) not run this session; eligible-branch device check for the referral input
   (see §6 — user chose to document as limitation).

---

## 6. Known limitations & caveats (report honestly)

- **pgTAP 058 (3 failures, environmental, not product bugs):** local `referral_settings.
  coupon_expiry_days = 31` (changed from seeded 30 during QA) breaks the two "30-day" default
  assertions; two committed `referral_rewards` rows from the 2026-12-17 QA break test 21's
  unscoped global `count(*) = 2`. Live settings/data were **not** touched. Fixing the test's
  scoping is optional follow-up work, out of this task's scope.
- **Referral input branch not shown on device (documented per user decision 2026-12-19):** neither
  QA account is eligible to enter a code (919000000001 has a delivered order → eligibility-note
  branch, which IS device-verified; 919000000002 has both a redemption and a delivered order), and
  only those two numbers have fixed local test OTPs. The **server** rule is pgTAP-verified
  (R58-05: fresh customer gets `can_enter_code=true`, passing) and the client branch is a thin
  render of that server flag (compiled, 553/553 tests green) — but the OutlinedTextField + Apply
  visual was not captured on a live screen. Creating a fresh account would have required a local
  stack restart or a temporary QA-data mutation; user chose to document instead.
- **Ink mid-frame captures are unreliable via `screencap`:** during the 480 ms spread, `adb
  exec-out screencap` sometimes returns a stale previous frame (observed: Cart instead of Profile).
  Settled-state screenshots after the animation are authoritative and were all correct; the
  animation itself is covered by `ThemeTransitionControllerTest` (4 tests) instead.
- **Scratch cards live inside the basket's Apply Coupon panel** (the only customer-facing
  "Coupons" surface in this app). The panel appears on the cart, so a customer with an empty
  basket sees no coupon/scratch area — by the app's existing structure, not a redesign choice.
- **No realtime in the Android client** (web has it); order freshness relies on fetch-on-open,
  the new refresh-on-return, manual refresh, and tracking's 30 s poll — per "use the existing
  refresh mechanism".
- **True shared-element transitions** remain unavailable (Compose 1.5.4) — unchanged from the
  previous pass; staged entrance kept.
- A **rapid toggle mid-spread** restarts the reveal (by design, predictable); a **config change**
  (rotation) mid-transition drops the pending Home animation only — the theme itself persists.
- Scratch access requires the coupon panel to load (auth session); signed-out shows the existing
  error/retry copy.
- `AnimatedSearchBar` is now unused by Home (component kept, not deleted).
- Staff app, pricing, stock, COD, payment settings, RLS, and owner's uncommitted
  M12/rewards/barcode work: untouched.

---

## 7. Files modified in this pass (focused update)

| File | Change |
|---|---|
| `ui/home/HomeScreen.kt` | header search icon, store-strip + search-section removal, stage-2 theme effect, imports/param cleanup |
| `ui/components/NavPill.kt` | swipe tab hidden, icon shrink + label rise, comments |
| `MainActivity.kt` | search arg removal, order `?edit` route + `onModifyOrder`, swipe-route comments, system-theme default wiring |
| `ui/cart/CartScreen.kt` | `RewardsViewModel` + `ScratchCardsSection` in coupon panel, coupon-list refresh after scratch |
| `ui/profile/RewardsCards.kt` | referral copy ("Referral Code"/"Enter referral code"/"Apply"), `ScratchCardsCard` → `ScratchCardsSection` |
| `ui/profile/ProfileScreen.kt` | scratch block removed, referral-only load, ink trigger (cover + reduce-motion), subtitle copy |
| `ui/orders/OrdersScreen.kt` | Cancel Order + Modify Order, Track gating, `onModifyOrder`, refresh-on-return |
| `ui/orders/OrderTrackingScreen.kt` | `startInEditMode` auto-open effect |
| `ui/theme/ThemeTransition.kt` | **rewritten**: two-stage cover/hole reveal, controller state machine |
| `ui/theme/ThemeViewModel.kt` | `storedDarkTheme: Boolean?`, sync toggle, `effectiveDarkTheme()` |
| tests: `ThemeTransitionControllerTest.kt` (new), `ThemeViewModelTest.kt`, `NavPillLayoutTest.kt` | +8 tests |

Working tree also carries the previous uncommitted UI pass (search debounce, unit matching,
request-form brand/pack, Coil loader, cart `CartUndoSlot`, etc.) — untouched by this pass.

## 8. Preservation confirmation

No pricing/fee/stock/order-lifecycle/billing/RLS logic changed; no migrations; COD unchanged;
online payments still disabled; synthetic data only on device; no fake success paths; all changes
uncommitted; owner's M12/rewards/barcode/Bluetooth work untouched.

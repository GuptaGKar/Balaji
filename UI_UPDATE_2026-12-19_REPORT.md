# Balaji Customer App — Focused UI & Feature Update: Implementation Report

**Date:** 2026-12-19 · **Branch:** `feat/swipe-to-shop` (all changes **uncommitted**) ·
**Device:** Galaxy A34, real package `com.balaji.provision`, synthetic data only ·
**Companion files:** `UI_UPDATE_2026-12-19_STATUS.md` (skills/gates/limitations detail),
`docs/DECISIONS.md` (decision log entry).

---

## 1. Skills used (actually loaded and applied)

Seven skills were read during implementation and shaped the code directly — not just referenced:

| Skill | What it changed |
|---|---|
| `ui-ux-pro-max` | Header action cluster as one group (search + bell, 48 dp targets), restraint pass when removing the QA box (no dead space), nav ≤ 5 destinations, no clipped labels |
| `material-3` | Nav selected-state pattern (icon + label + container), Switch/Button roles, tonal colors from `MaterialTheme.colorScheme`, shape tokens |
| `mobile-design` | ≥ 48 dp touch targets everywhere, all-states handling (loading/error/signed-out in scratch block), light + dark parity, one accent color |
| `jetpack-compose-performance` | All animated values read in **draw phase only** (`graphicsLayer { }` lambdas for icon scale / label alpha), zero recomposition per animation frame |
| `compose-animations` | `animateFloatAsState` with `label`, spring for interruptible icon scale, `tween` for 260–480 ms timing |
| `compose-effects` | Exhaustive `LaunchedEffect` keys, consumed-once flags via `rememberSaveable`, stage-2 Home effect |
| `compose-modifier-system` | Ink overlay via `drawWithCache` + `Path.rewind()` (one path reused), `Modifier` order (clip → clickable → semantics), no `Modifier.composed` |

**Conflict resolution:** `mobile-design` prefers new M3 `Surface` defaults, but the app's
existing `liquidGlass` / `BalajiDesign` system defines its card look — the existing architecture
won everywhere; no new visual system was introduced. **Limitations:** shared-element transitions
impossible on Compose 1.5.4 (no `SharedTransitionLayout`); skills written for newer M3 were
applied only where they matched this stack.

## 2. Search icon moved to the Home header

24 dp search glyph in a 48 dp touch target immediately left of the notification bell (bell
upgraded to the same target). Tapping opens the **existing** search interface (`focusSearch=true`)
— no duplicate search implementation. The old in-content search entry (`HomeSearchSection`,
`AnimatedSearchBar` usage, debounce const, `onSearchWithQuery` param) was removed; the components
themselves stay isolated in `StorefrontComponents.kt`. Coach mark `home-search` retargeted.
**Verified on device:** icon renders at `[641,156]`, tap opens "All products" search, focused.

## 3. Bottom QA banner removed

The `store_strip` item and the whole `StoreStrip` composable ("Balaji Provision Store / OPEN /
delivery window / payment" glass box) deleted — Home was its only call site. Legal footer kept;
rails feed straight into it, so no blank gap. **Verified on device:** neither the QA box nor the
old store strip appears anywhere on Home.

## 4. Equal-width animated bottom navigation

`NavPill.kt`: 4 tabs (Home / Categories / Orders / Basket), equal slots via the existing
`weight(1f)` contract (pinned by `NavPillLayoutTest`). Unselected = icon only; selected = icon
**shrinks to 0.88** (`animateFloatAsState` + spring, read in a `graphicsLayer` lambda → draw
phase) with the label fading in and rising 3 dp beneath. Label space is always reserved, so
selection changes cause no jump/resize/overlap, and only one label shows at a time. Reduce-motion
→ instant states; capsule slide unchanged. **Verified on device:** 4 equal slots, label swaps
Home→Orders on tap, no jump.

## 5. Scratch cards moved to Coupons (single surface)

Profile no longer loads or renders scratch cards (`ScratchCardsCard` call + fetch removed; Profile
loads referral state only). The basket's **Apply Coupon panel** — the app's only customer-facing
"Coupons" surface — gained a `ScratchCardsSection` above "Available coupons": progress line,
available count, scratch action and reveal card reuse the same logic (refactored, not
duplicated); a fresh reveal immediately reloads the coupon list. Backend/redemption logic
untouched. **Verified on device:** section renders in the panel with "Delivered orders: 8 · Next
card in 2 delivered orders" and a revealed `SCR-HUUF9P`.

## 6. Referral system — one code per account, backend-enforced

- **Unlimited sharing:** confirmed no limit exists anywhere (Copy/Share buttons + share intent).
- **Exactly ONE redeemed code per account — already enforced at the DB level; no migration
  added** (adding one would be redundant): `referral_redemptions.referee_id UNIQUE` + `no_self`
  CHECK confirmed in the **live local DB**, and the live `enter_referral_code` has the
  `SELF_REFERRAL` guard, `ALREADY_REFERRED` pre-check and an `EXCEPTION WHEN unique_violation`
  catch (covers concurrent/cross-device duplicates). pgTAP `058_referrals.sql`: **30/33**, the 3
  failures environmental (live `coupon_expiry_days=31` vs test's 30; two committed QA reward rows
  break an unscoped `count(*)=2`); all core one-code assertions pass.
- **Profile entry:** section titled **"Referral Code"** with input labelled **"Enter referral
  code"** + **Apply** button (TalkBack `contentDescription`); redeemed state shows "Referral code
  applied: <code>" and the form never returns. Server messages surface empty/invalid, unknown,
  self, already-used and not-eligible errors. No reward amounts or policy invented —
  provisional defaults untouched.
- **Device:** section + share UI + eligibility note verified live; the *eligible* input branch
  could not be shown (no eligible QA account with a fixed test OTP — documented limitation,
  §10; server flag `can_enter_code=true` for fresh customers is pgTAP-verified R58-05).

## 7. Conditional order actions (real status only)

Pending (`pending_review` + `canCancel`) → **Cancel Order** (existing confirmation dialog) +
**Modify Order**. Modify navigates to `order/{id}?edit=true`; `OrderTrackingScreen` auto-opens
the **existing** editor via a consumed-once flag, gated by a freshly fetched `order.canEdit` — if
the order was accepted meanwhile, nothing opens (the button never lies). Accepted/prepared and
later → Cancel/Modify gone, **Track Order** shown; previous orders keep Rate/View Details.
Everything keys off `order.status` from the backend — no timers, no simulation. Refresh hardened:
the list re-fetches whenever the screen re-enters composition. **Verified on device end-to-end:**
pending card showed both buttons → Modify opened tracking with the editor open → Cancel
confirmed → DB shows `BPS-261217-5636 = cancelled` and the card moved to Previous → an accepted
card showed Track Order only.

## 8. Swipe-to-Shop temporarily removed (re-enableable)

Nav tab removed from `customerNavItems()`; grep confirmed no other entry points existed. The
`swipe-shop` route, `SwipeShopScreen`, `SwipeShopViewModel`, deck logic and their tests are all
intact and the route stays registered with a comment — **re-enabling = adding the `NavItem` back
and nothing else** (regression-pinned by `NavPillLayoutTest.swipe tab is temporarily hidden`).
No background work exists for it (VM only loads when the screen composes). **Verified on
device:** no tab, no entry point anywhere.

## 9. Two-stage ink-spread theme transition + system default

`ThemeTransition.kt` rewritten around an **old-theme cover with an expanding even-odd circular
hole**: the cover captures `MaterialTheme.colorScheme.background` pre-flip, the theme flips
**synchronously in the same frame behind full coverage** (no visible instant switch, and the
library-default-color flash from the old implementation is now structurally impossible), and a
single reused `Path` (`drawWithCache` + `Path.rewind()`) masks the reveal, animated at 480 ms and
read only in the draw phase.

- **Stage 1:** Profile switch → reveal expands from the switch's position.
- **Stage 2:** Home becomes visible → second reveal continues the change; armed at toggle,
  consumed exactly once, never replayed at launch or on later navigation, never animated while
  Home is off-screen. A second toggle mid-spread supersedes the first (serial-keyed restart).
- **System default:** `storedDarkTheme: Boolean?` (null = follow system) +
  `effectiveDarkTheme(stored, systemDark)` — the app follows the Android system theme until the
  customer chooses manually; DataStore persists the choice across restarts.
- **Reduced motion:** overlay skipped entirely → instant theme (`rememberReduceMotion()` reads
  `animator_duration_scale`; wired in Profile and Home).

**Verified on device:** Profile toggle → dark stage 1; return to Home → stage 2 consumed, Home
dark; force-stop + relaunch → dark from the first settled frame with **no startup replay and no
white flash**; `animator_duration_scale = 0` → toggle applied the full light theme instantly with
no circle (scale restored to 1); final state left dark, as tested.

## 10. Verification, tests and limitations

**Gates (all actually executed):**

| Gate | Result |
|---|---|
| `compileCustomerDebugKotlin` | ✅ |
| `testCustomerDebugUnitTest` | ✅ **553/553**, 0 failures (545 baseline + 8 new) |
| `testStaffDebugUnitTest` | ✅ **553/553**, 0 failures |
| `lintCustomerDebug` | ✅ 9 errors / 76 warnings / 4 hints = **exact baseline** (all in untouched Bluetooth files) |
| `assembleCustomerDebug` | ✅ APK 73.8 MB |
| pgTAP `058_referrals.sql` | 30/33 — 3 environmental failures, core assertions pass |
| On-device pass | ✅ all checks in §2–§9; `FATAL EXCEPTION` = 0 in logcat |

**New tests:** `ThemeTransitionControllerTest` (4), `ThemeViewModelTest` (+3), `NavPillLayoutTest`
(+1).

**Limitations (honest):** eligible-branch referral input not shown on device (§6); `adb screencap`
can return a stale frame mid-animation (settled screenshots authoritative); scratch/coupons only
visible with a non-empty basket (existing app structure); no realtime in the Android client
(fetch-on-open + refresh-on-return + 30 s poll, per "existing refresh mechanism"); instrumentation
(`androidTest`) suite not run this session; Compose 1.5.4 rules out true shared-element
transitions; pgTAP's 3 failures and the logged `quote_cart` `display_qty` case bug are pre-existing
and untouched.

**Preservation:** no pricing/fee/stock/order-lifecycle/billing/RLS logic changed; no migrations;
COD unchanged; online payments still disabled; no fake success paths or mock data; staff app and
the owner's M12/rewards/barcode/Bluetooth work untouched; everything left **uncommitted**.

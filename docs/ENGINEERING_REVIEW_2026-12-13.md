# Balaji Provision Store — Engineering Review & Development Roadmap

**Date:** 2026-12-13
**Scope:** `GuptaGKar/Balaji` @ `d1eebad` — Android customer + staff (169 Kotlin files), Next.js dashboard
(90 TS/TSX), Supabase Postgres (79 migrations, 56 pgTAP suites).
**Method:** source read across all four surfaces, plus *executed* verification (Gradle, `tsc`, node tests,
python guards, pgTAP against a live local Postgres, `npm audit`, GitHub Actions API).

Evidence legend: **[CONFIRMED]** = reproduced or read directly by me in this session.
**[AUDITED]** = established by a deep source read; correct as far as the code shows, not runtime-reproduced.
**[SUSPECTED]** = plausible from code, needs runtime/data proof.

> Honesty note: nothing in this document was taken on trust from `README`, `PROJECT_STATUS.md` or earlier
> reports — several of those are now stale (see §3.1). Every test claim below states whether it was run.

---

## 1. Executive technical assessment

**The product is real and the core money path is sound. The verification layer around it is not.**

What is genuinely good, and verified rather than asserted:

- **Money is server-authoritative.** The newest `place_order` / `quote_cart` never accept a client price,
  fee or total; money is integer paise with `>= 0` CHECKs; the order path re-computes from DB rows.
  **[AUDITED]**
- **Order idempotency works, including concurrency.** `idempotency_keys` is keyed `(user_id, scope, key)`;
  a replayed key returns the cached response, a different payload hash returns `IDEMPOTENCY_MISMATCH`, and
  a concurrent duplicate blocks on the primary key then replays. **[AUDITED]**
- **No oversell.** `place_order` locks every product `FOR UPDATE` in a stable UUID order before
  decrementing; `pos_complete_sale` does the same. Negative stock is impossible by lock *and* by CHECK.
  **[AUDITED]**
- **RLS on every table**, no `anon` write policy anywhere, and every `SECURITY DEFINER` function pins
  `search_path`. **[AUDITED]**
- **The Play/direct-update split is done properly.** The Play flavour's manifest removes
  `REQUEST_INSTALL_PACKAGES` with `tools:node="remove"` and swaps the APK updater for an inert surface.
  **[CONFIRMED]**
- **Guards, node tests and type-check are green.** `python3 -m unittest` 8/8, `check_guards.sh` passes
  (no minimum-order concept, no hard-coded thresholds), `npm run type-check` exit 0, 51/51 node tests,
  prettier clean. **[CONFIRMED — executed this session]**

What is not good, and is the actual risk:

1. **Continuous integration is switched off.** The workflow state is `disabled_manually`, so no push runs
   any check. The last runs that did run (up to 2026-11-23) **all failed** — 3 of 4 jobs. The project has
   been shipping to a real store with this safety net non-existent, and `PROJECT_STATUS.md` still presents
   CI as a thing that merely "has never been green". **[CONFIRMED]**
2. **Three pgTAP suites fail right now**, reproduced against a migrated local database — including one that
   encodes a **privacy** contract (account deletion) that the database does not meet. **[CONFIRMED]**
3. **The delivery-zone gate is fail-closed with no zones drawn.** Locally, 0 of 2 service areas carry a
   polygon and `resolve_delivery_zone()` returns *nothing* for the store's own coordinates, so every order
   would answer `OUT_OF_AREA`. This is the newest, most consequential business rule in the tree. Whether
   the live project has polygons drawn is **not verifiable from here** and must be checked by the owner
   before the next release. **[CONFIRMED locally / live unverified]**
4. **Two P1 authorization gaps sit exactly where money is.** `bills`/`bill_items` are `FOR ALL` writable by
   staff over PostgREST (bypassing `void_bill`/`pos_complete_sale` and the audit trail), and a staff token
   can `UPDATE products SET price_paise = 0` directly, bypassing the `> 0` guard added in
   `20261107000001`. **[AUDITED]**
5. **Cross-account cart leakage on sign-out** (coupon code, delivery PIN, drop point survive into the next
   account's session, because the whole cart lives in a `@Singleton` and `signOut()` never calls
   `removeCoupon()`). **[CONFIRMED — read line by line]**

**Verdict.** Stabilisation first. The architecture does not need rebuilding, and the plan's instinct to
preserve it is right. What is missing is *proof*: a CI that runs, tests that pass, and a handful of
server-side guards tightened where a client can currently write money directly.

---

## 2. Current architecture assessment

| Surface | State | Assessment |
|---|---|---|
| **Postgres / RLS / RPC** | Strong | Server-authoritative pricing, real idempotency, real locking, RLS everywhere. The weak points are *policy* looseness (bills, product price column) not design. |
| **Android data layer** | Mixed | Repositories exist and are used for cart, manager, rider, account, favourites, storefront. But `ProductViewModel`, `HomeViewModel` and `OrdersViewModel` inject `SupabaseApi` and fetch directly, bypassing the repository for catalogue/orders/home. |
| **Android UI/state** | Adequate | Compose + Hilt + ViewModel consistently. `collectAsState()` is used ~30 times and `collectAsStateWithLifecycle` never, so state collection continues while backgrounded. |
| **Android offline/realtime** | Absent | No `ConnectivityManager` usage anywhere, no automatic retry/backoff, and **no Supabase Realtime at all** — liveness is polling (driver 20 s, tracking 30 s) and the orders list does not auto-refresh. |
| **Web dashboard** | Workable | Almost every `(admin)` page is a client component; server components are the exception. That pushes authorization decisioning to the client + RLS. Authorization *is* enforced for pages (middleware + layout) but **not** for `/api/*`. |
| **Web data access** | Mixed | Correct: POS is fully server-priced/numbered, stock goes through `adjust_stock`, no client-side money math. Incorrect: `select('*')` and hard caps instead of pagination (1000 products, 500 orders, 300 bills) silently truncate. |
| **Release engineering** | Good but unexercised | Play/direct isolation is right; R8 keep rules are in place; `releases/` is stale relative to `play asset/`. |

---

## 3. Confirmed bugs and risks

### 3.1 Documents that are now wrong (fix the docs, they mislead)

| Doc | Claim | Reality |
|---|---|---|
| `docs/PROJECT_STATUS.md` | "Version 1.7 (versionCode 8)"; "No push notifications"; "pgTAP never executed"; current state 2026-11-05 | Shipping 1.17 (19); push **is** implemented (pg_cron + pg_net → `send-push`, FCM v1, `push_queue`); pgTAP runs and 3 suites fail. **[CONFIRMED]** |
| `docs/PROJECT_STATUS.md` | "CI has never been green… `guards` is the only job that passes" | Still true in substance, but the workflow is now **disabled**, which is worse and is not recorded. **[CONFIRMED]** |

### 3.2 P0 — stop-the-line

**P0-1 · CI is disabled; no check runs on any push.** `gh api …/actions/workflows` → `state: disabled_manually`.
Last enabled runs: `guards` PASS; `db-tests` FAIL; `android` FAIL; `web-checks` FAIL. **[CONFIRMED]**
*Impact:* every change since 2026-11-23, including the 1.17 release bundle, has been unverified by automation.

### 3.3 P1 — fix before the next release

**P1-1 · Zone gate would reject every order with the current data.** `20261201000001_zone_polygon_gate.sql`
makes a covering drawn polygon the only deliverability gate. Locally `service_areas` has 0 polygons,
2 PIN rows, and `resolve_delivery_zone(30.017125, 77.407331)` → *no rows* → `place_order` returns
`OUT_OF_AREA`. **[CONFIRMED locally]**
*Action:* the owner must draw the zones in the dashboard (or decide to keep a PIN fallback), then a pgTAP
test must pin "an address inside a drawn zone can order".

**P1-2 · Account deletion leaves personal data and does not handle media.**
`delete_my_account` (`20261023000003_account_deletion.sql:62-141`) scrubs addresses, orders, bills, status
events, outbox, inventory notes and audit logs — but **never deletes `product_requests` or `order_reviews`**,
whose columns hold arbitrary customer-written text (and a request photo path). The suite expects 0 rows and
finds 1. It also never returns the `MEDIA_CLEANUP_REQUIRED` the suite expects for order images / proofs /
uploads, so order photos stay in a **public-read bucket** after a "successful" deletion. **[CONFIRMED —
executed the suite and read the function]**
*Impact:* Play data-deletion policy and the app's own privacy page; a customer who deletes their account
can still have their order photo fetchable by URL.

**P1-3 · `bills` / `bill_items` are directly writable by staff/manager.**
`20261014000016:444` and `:462` create `FOR ALL … TO authenticated USING (current_role() IN
('staff','manager'))` with no column allow-list and no later `REVOKE` (contrast `orders`, whose writes were
revoked in `20261102000003`). **[AUDITED]**
*Impact:* a staff client can `UPDATE bills SET grand_total_paise = …` or `DELETE` a bill over PostgREST,
bypassing `void_bill()`, `pos_complete_sale()` and the audit trail — i.e. financial records are editable.

**P1-4 · Staff can zero a product price without the guard.** `GRANT UPDATE (mrp_paise, price_paise)` plus
`products_update_staff_manager` (`20261026000005:16,24-27`) allows a direct `UPDATE products SET
price_paise = 0`. The `> 0` rule added in `20261107000001:69` exists only inside `update_product_price`, and
the table CHECK is merely `price_paise >= 0`. **[AUDITED]**
*Impact:* a single staff call puts a product on sale at zero; the order path would faithfully charge ₹0.

**P1-5 · `/api/*` gets session checks but not profile checks.** `web/src/middleware.ts:84` guards the whole
role/`is_active`/`must_change_password` block with `!isApi`. `api/staff/route.ts` re-checks properly itself,
but `api/bills/[id]/pdf/route.ts:17` and `api/order-media/route.ts:28` are **session-only**, so a
deactivated staff member with an unexpired JWT still reaches them (safety then rests entirely on the
`get_bill` RPC and Storage RLS). **[AUDITED]**
*Impact:* authorization-by-per-route-diligence; the next route someone adds will inherit the gap.

**P1-6 · Cart state leaks across accounts on sign-out.** `CartRepository.clearCart()`
(`data/repository/CartRepository.kt:278-289`) clears line items + the two order-attempt fields but **not**
`pendingCouponCode` (:76), `pendingFreeItemId`, `deliveryPin` (:79) or `deliveryPoint` (:87); the only
resetter is `removeCoupon()`, and `AuthViewModel.signOut()` (`ui/auth/AuthViewModel.kt:170-176`) calls only
`clearCart()`. **[CONFIRMED — read directly]**
*Impact:* the next account is quoted with the previous customer's coupon and the previous customer's
delivery PIN/drop point, so it can display a fee/area that belongs to someone else. The server still
validates the coupon and the zone, so this is a wrong-quote/confusion bug rather than a payment exploit —
but it is exactly the "cart cleanup on sign-out" concern.

**P1-7 · Order idempotency key is in-memory only.** `pendingOrderKey` / `pendingOrderSignature`
(`CartRepository.kt:73-74`) are plain fields; they are dropped on process death and on any cart mutation,
and nothing persists them to DataStore. **[CONFIRMED]** *Impact:* a crash mid-submit produces a fresh
`CHK-…` on retry, so if the first call reached the server the customer can get a **duplicate order**
(suspected; the server cannot dedupe a different key).

**P1-8 · npm audit is red.** Executed `npm audit --omit=dev`: **1 critical** (`maplibre-gl < 5.24.1`, XSS
sanitizer bypass) and **1 moderate** (`next ≤ 15.5.28`, three advisories incl. HttpOnly cookie exposure on
Edge routes). Fixes are available but are breaking (maplibre 6.x, next 15.5.29). **[CONFIRMED — executed]**

### 3.4 P2 — reliability, correctness, performance

| Ref | Finding | Evidence |
|---|---|---|
| P2-1 | Coupon `usage_limit` is not serialized: checked at quote time only, incremented without `FOR UPDATE`, so two concurrent checkouts can exceed the limit. **[AUDITED]** | `20261102000010:424`, `20261201000001:388-393` |
| P2-2 | `remove_order_item` recomputes the fee with the store-wide rule, not the order's PIN/zone rule, so an edit can change the fee to the wrong rule. **[AUDITED]** | `20261014000018:724` |
| P2-3 | Product search is `ILIKE '%…%'` with no trigram/GIN index → sequential scan. **[AUDITED]** | `20261023000002:356-358` |
| P2-4 | Web `(admin)` pages are client components fetching in the browser; `select('*')` and hard caps (products 1000, orders 500, bills 300) silently truncate with no pagination. **[AUDITED]** | `orders/page.tsx:129`, `inventory/page.tsx:80`, `billing/page.tsx:42` |
| P2-5 | Web Realtime watches **only** `orders`, and replaces the list by refetching; edits to `order_items`/`bills`/`order_proofs` do not refresh an open order modal. **[AUDITED]** | `orders/page.tsx:244-255` |
| P2-6 | Android catalogue is capped at 1000 with no paging (`BUG-024`, PARTIALLY FIXED), so a growing store silently loses products — and any product missing from the catalogue cannot be resolved by the storefront, so a composed section vanishes. **[AUDITED]** | `ProductViewModel.kt:229` |
| P2-7 | Android has no connectivity detection and no automatic retry; failures surface as generic copy and a manual retry. **[AUDITED]** | No `ConnectivityManager` hits in `src/main` |
| P2-8 | Catalogue cache (`CatalogRepository.liveProducts`) has no TTL and no invalidation on price/stock change; storefront cache does (5 min + invalidate) — inconsistent. **[AUDITED]** | `CatalogRepository.kt:23-33` |
| P2-9 | `collectAsState()` used everywhere, `collectAsStateWithLifecycle` never → work continues while backgrounded. **[AUDITED]** | ~30 sites |
| P2-10 | Android role gating is client-side only (`BuildConfig.IS_STAFF`, `MainActivity.kt:302-306`, `StaffApp.kt:47-51`); server enforcement unproven for staff RPCs. **[SUSPECTED]** | needs a customer-JWT probe |
| P2-11 | `/api/staff` returns raw GoTrue/Postgres error text to the client; several dashboard pages surface raw Supabase messages. **[AUDITED]** | `api/staff/route.ts:101,120,167` |
| P2-12 | Staff `is_active` is toggled by a direct table update while riders use the `set_rider_active` RPC — inconsistent, possible audit bypass. **[AUDITED]** | `staff/page.tsx:125-128` |

### 3.5 P3 — hygiene, accuracy, accessibility

- `eligible_subtotal(jsonb)` is still granted to `anon` (never revoked) and takes `FOR SHARE` locks.
  **[AUDITED]**
- Migration `202610260000051_security_rls_fix.sql` carries a 15-digit prefix, violating the strict
  14-digit convention (sorts fine). **[CONFIRMED]**
- `anon` can read per-area fee/threshold columns despite the map view existing to prevent exactly that.
  **[AUDITED]**
- No index on `order_items(product_id)` / `bill_items(product_id)`; no `notification_outbox(status)`;
  `get_delivery_zone_coverage` runs a correlated spatial count per area. **[AUDITED]**
- Open UI defects carried in the bug register: **BUG-010** (52 of 89 products load images from third-party
  URLs — privacy *and* reliability), **BUG-011 resolved**, **BUG-013** ADD label wraps, **BUG-025** rail card
  vs product screen can disagree on price (money display, deliberately unfixed — needs an owner decision),
  **BUG-027** specified fonts absent, **BUG-028** white-on-orange contrast accepted by the owner.
  **[CONFIRMED — from `QA_LOG.md`, not re-tested on a device]**
- Play media buckets (`order-images`, `order-proofs`) are public-read; anyone with a URL can view a proof.
- `web/src/types/` has no generated DB types; RPC JSON is cast, not parsed.
- 042's two failures are *test/data* drift rather than a code defect: the coverage feed emits rows for the
  two boundary-less areas. **[CONFIRMED — read the assertions and the data]**
- 023's failure is pure test drift: the DB *does* reject a negative price, but with the message
  "Selling price must be greater than zero" where the test asserts the older wording. **[CONFIRMED]**
- `supabase/tests/040` line 42 calls a **3-argument `like()`** that does not exist, which aborts the suite
  and reports a bad plan (15 planned, 7 run) — the test file itself needs fixing. **[CONFIRMED]**

### 3.6 Test/CI status (executed, not asserted)

| Check | Command | Result |
|---|---|---|
| Guards | `python3 -m unittest discover -s scripts/tests` | 8/8 OK **[CONFIRMED]** |
| Guards | `bash scripts/check_guards.sh` | pass — no minimum-order concept, no hard-coded thresholds **[CONFIRMED]** |
| Web types | `npm run type-check` | exit 0 **[CONFIRMED]** |
| Web tests | `npm run test` | 51/51 pass **[CONFIRMED]** |
| Web lint/format | `npm run lint` / `format:check` | 0 errors / 3 hook warnings; prettier clean **[CONFIRMED]** |
| pgTAP | `supabase test db` (local stack, 79 migrations) | **FAIL** — `Files=55, Tests=742`, 3 suites fail: 023, 040, 042 **[CONFIRMED]** |
| Android | `:app:testCustomerDebugUnitTest :app:testStaffDebugUnitTest` | baseline **BUILD SUCCESSFUL**, 389 tests/flavour **[CONFIRMED]** |
| npm audit | `npm audit --omit=dev` | 1 critical + 1 moderate **[CONFIRMED]** |
| CI | GitHub Actions API | `disabled_manually`; last runs all failed **[CONFIRMED]** |

`npm run lint` is worth a note: on Next 15.5 it shells out to `npx @next/codemod@canary next-lint-to-eslint-cli`,
i.e. the CI lint step is running a codemod tool. It works today but it is a fragile thing to have in a gate.

---

## 4. Security and data-integrity findings (summary)

Deliberately separated from "bugs" because these are policy looseness rather than crashes:

- **Financial records are client-writable** (P1-3) and **product prices are client-writable** (P1-4).
- **`/api/*` authorization is per-route, not systemic** (P1-5).
- **No manager MFA**, no documented Auth rate-limit review.
- **No CSP**; only baseline headers (`X-Frame-Options`, `nosniff`, `Referrer-Policy`, `Permissions-Policy`).
- **Media buckets are public-read**; combined with P1-2 a deleted account's photos remain fetchable.
- **Secrets posture is good**: no key/URL/JWT literals in tracked files, `.env*` untracked, service-role key
  confined to `web/src/server/supabaseAdmin.ts` (imported only by the `/api/staff` route handler).
  **[CONFIRMED — repo-wide grep]**

---

## 5. Development backlog (prioritised)

Ordered by (severity × blast radius) ÷ effort. "Depends on" is deliberate: a task whose verification depends
on CI should not be started before CI exists.

| # | Pri | Task | Depends on | Effort |
|---|---|---|---|---|
| B1 | P0 | Re-enable CI and get every job green (fix 3 pgTAP suites, replace `android-actions/setup-android@v3`, keep web/guards as gates) | — | M |
| B2 | P1 | Draw the delivery zones / decide the fallback, then pin it with a pgTAP "inside a drawn zone can order" test | owner decision | S (code) + owner time |
| B3 | P1 | Account deletion: delete `product_requests` + `order_reviews`, handle media with `MEDIA_CLEANUP_REQUIRED`, fix test 040's `like()` bug | B1 | M |
| B4 | P1 | Revoke direct `bills`/`bill_items` writes and the `price_paise` column grant; route through `void_bill`/`pos_complete_sale`/`update_product_price`; pgTAP proves a staff token cannot | B1 | S–M |
| B5 | P1 | Systemic API authorization: one shared server-side role+`is_active` assertion used by all `/api/*` handlers | B1 | S |
| B6 | P1 | Cart sign-out hygiene: clear coupon/free-item/PIN/point; regression test | B1 | S |
| B7 | P1 | Persist the order idempotency key across process death | B1, B6 | S |
| B8 | P1 | Dependency gate: maplibre (critical) and Next advisories; budget the breaking bumps with regression coverage | B1 | M |
| B9 | P2 | Android: automatic retry/backoff + connectivity state on the checkout path | B6 | M |
| B10 | P2 | Android: pagination for the catalogue (retire the 1000 cap) | — | M |
| B11 | P2 | Realtime: Android has none; web watches only `orders`. Decide where liveness is actually needed | — | M |
| B12 | P2 | Serialize coupon `usage_limit`; fix `remove_order_item` fee rule; add trigram index for search | B1 | S–M |
| B13 | P2 | Web pagination + narrower selects; stop truncating at 1000/500/300 | — | M |
| B14 | P2 | Public media buckets → private + signed URLs | B3 | M |
| B15 | P3 | Doc truth pass (`PROJECT_STATUS.md`, stale version/push/pgTAP claims); migration prefix fix; `anon` grants/columns; missing indexes | — | S |

---

## 6. Four-stage roadmap

### Stage 1 — Stabilisation
**Goal: trustworthy verification, no known-broken checks.**
- B1, B3 (test-file part), B4, B5, B6, B7, B15 (doc truth pass).
- B2 as an owner decision with a documentation outcome, because nothing can be *shipped* until the zone
  question is answered.
**Definition of done:** CI enabled and green on `main` and the feature branch; `supabase test db` 0 failures;
both flavour unit-test suites green; guards + web gates green; `DECISIONS.md` records the zone-gate decision
and any gate that could not run (with the reason).
**Parallel-safe:** B4/B5 (SQL + web) alongside B6/B7 (Android) — different files, no shared contract change.
B1 must land first or land together with the first three.

### Stage 2 — Core workflow reliability
**Goal: prove the seven cross-platform workflows, not just the code paths.**
- Workflow proofs: price change → app; stock change → availability in both apps; order → manager alert;
  status → customer/rider; rider completion → order + movements + bill consistency; zone edit → checkout;
  reconnect → no duplicates and no stale data.
- B9, B10, B12, B13; B11 scoped to where liveness is genuinely needed.
**Definition of done:** each of the seven workflows is walked end-to-end with a written evidence record
(screens/IDs/queries), and every gap found becomes a test or a logged risk.
**Parallel-safe:** Android (B9, B10) ∥ web (B13) ∥ SQL (B12).

### Stage 3 — Production readiness
**Goal: shippable and recoverable.**
- B8 (dependencies), B14 (private media), CSP, manager MFA decision, rate-limit review.
- Backup **restore drill**, rollback procedure, runbook (pause orders, reset a rider, void a bill, reconcile
  COD, roll back a bad APK), production smoke checklist.
- Play artefact truth: regenerate/verify the 1.17 bundle against the current tree; retire the stale
  `releases/` entry points; confirm the published app and its versionCode.
**Definition of done:** a signed release installed on a device, one real order walked in production-like
conditions, restore drill performed, privacy/terms reviewed, no open S1/S2.

### Stage 4 — Optimisation and enhancements
**Goal: only once the above is boring.**
- Performance on a low-end device/slow network; accessibility pass (including the accepted BUG-028
  contrast question); operational niceties that reduce manual work (COD reconciliation, low-stock surfacing);
  and finally features. BUG-025's canonical-variant question belongs here, as an owner decision that changes
  money display.

**Explicitly not yet:** the features listed in §9.

---

## 7. Top 5 tasks, and why they come first

1. **B1 — Re-enable CI and make it green.** *Why first:* without it, every other fix in this document is
   unverifiable, and the 1.17 release already went out on that basis. It is also the cheapest way to stop
   new regressions while fixing old ones — and it is the only task that makes the *rest* of this list
   cheaper. Start here even though it is not the most severe individual bug.
2. **B2 — Resolve the zone gate.** *Why second:* it is the only finding that can stop **100% of orders**
   rather than corrupt some. It is also small in code and blocked only on an owner decision plus drawing
   polygons, so it has the best severity-to-effort ratio in the tree.
3. **B3 — Account deletion (PII + media).** *Why third:* it is a privacy/compliance failure with a *public*
   blast radius (a photo URL that still works after deletion) and it is currently hidden behind a red test
   that nobody can see because CI is off.
4. **B4 — Close the direct financial write paths.** *Why fourth:* financial integrity is the one thing a
   small store cannot reconstruct after the fact. It is small, surgical SQL plus one pgTAP suite, and it
   removes the only client-reachable way to edit money directly.
5. **B5 — Systemic API authorization.** *Why fifth:* it converts a growing pile of per-route diligence into
   one enforced rule, which is what stops the P1-5 class from recurring every time a route is added.

*Runner-up deliberately not in the top 5:* B6/B7 (cart sign-out + idempotency). Both are real and cheap;
they rank below B3–B5 only because their impact is a wrong quote/possible duplicate rather than data loss or
financial corruption.

---

## 8. Testing and release-readiness checklist

**Per change**
- [ ] Format, lint, type-check, unit tests executed and *reported with real numbers*.
- [ ] A regression test for every meaningful fix (pgTAP for SQL, JVM for Android, node for web).
- [ ] Migrations only — never edit an applied file; 14-digit prefix; `NOTIFY pgrst, 'reload schema'`.
- [ ] `GRANT`s name the real signature via `to_regprocedure`; never `GRANT ALL`.
- [ ] No RLS/authorization weakened to make something pass.

**Before any release**
- [ ] CI green on the release commit (this is currently impossible — that is the point of B1).
- [ ] `supabase test db` 0 failures; guards + web gates green; both flavour suites green.
- [ ] Zone gate verified against the *live* zone data, not a local database.
- [ ] Signed release installed on a device; one full COD order walked end to end.
- [ ] `npm audit` reviewed with an explicit decision per finding.
- [ ] Version/artefact truth: `versionCode`/`versionName`, the tracked bundle, the release notes and the Play
      console all agree.
- [ ] Restore drill performed; rollback procedure written and rehearsed.
- [ ] No secrets, no PII, no customer data in the diff (this repo has had one PII push incident —
      `docs/INCIDENT-2026-11-06-qa-pii-push.md`).

---

## 9. What should NOT be developed yet

Do not start any of these while Stage 1 is open:

- **New customer-facing features**, including further UI redesigns, animations or discovery modes.
- **Online payments / UPI / refunds** — the gate is closed by design and needs an owner decision first.
- **Loyalty, WhatsApp, substitutions, delivery slots, GST/bill labelling** — all BLOCKED policy decisions;
  build them as configurable settings with a safe default and OFF, never as invented rules.
- **Advanced analytics / dashboards** beyond the existing reports.
- **Push/SMS expansion** — push exists and works; broadening channels adds cost and policy surface.
- **A PWA/mobile web customer app**, a second cart, or a second pricing implementation anywhere.
- **Making `releases/` a full archive of every build** — the repo is already ~1.5 GB.

---

## 10. Effort summary

| Stage | Tasks | Ship-blocking? | Rough cost |
|---|---|---|---|
| 1 Stabilisation | B1, B3–B7, B15 | Yes | ~1–2 focused weeks |
| 2 Core workflow reliability | 7 workflow proofs, B9–B13 | Yes for launch | ~2–3 weeks |
| 3 Production readiness | B8, B14, CSP, MFA, drills, runbook | Yes for launch | ~1–2 weeks |
| 4 Optimisation | perf/a11y/ops, then BUG-025, then features | No | continuous |

The single highest-leverage hour available to this project is re-enabling CI; the single highest-leverage
*decision* is what to do about the zone gate.

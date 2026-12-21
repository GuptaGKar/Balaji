# Barcode label printing (staff app)

Print 50 × 25 mm Code 128 shelf/product labels on a Bluetooth thermal printer
(Atpos E58 or a compatible 203 dpi, 1-up gap-label unit) from the staff app.

Open **Stock → Barcode labels**. The module is staff/manager only; the customer
app has no entry point, and every server call re-checks the role.

## What a label contains

Rendered at 384 × 200 dots (48 mm printable width on a 58 mm-class head, 25 mm
high) so nothing clips:

| Part | Default | Toggle |
| --- | --- | --- |
| Store name | on | "Store name" chip |
| Product name (2 lines, auto-fitted) | always | — |
| Variant / pack ("500 ml", "1 kg") | when the product has one | — |
| Selling price ("₹28.00 / pack") | on | "Price" chip |
| MRP ("MRP ₹30.00") | on, only when MRP > price | "MRP" chip |
| Code 128 symbol + quiet zones | always | — |
| Human-readable number ("2000 0000 0001") | always | — |

The same rasterizer produces the preview image and the printer bytes, so what
staff see is what is sent.

## Barcodes

Each `products` row is already one sellable SKU (one variant/pack), so the
barcode lives on that row — there is no second catalogue.

* A product with an imported barcode keeps it; it is never overwritten.
* A product with no barcode is assigned a persistent internal value on the
  first preview: 12 digits from `public.label_barcode_seq`, starting
  `200000000001`, prefix `2`, maximum `299999999999`.
* Assignment is idempotent (`ensure_product_barcodes`). Opening preview or
  printing again returns the same value; nothing is regenerated per print.
* `idx_products_barcode_unique` rejects duplicates.
* Internal numbers encode as Code 128 subset C (six digit pairs), which is short
  and scans reliably at 203 dpi.

## Printer setup

1. Pair the printer once in Android **Settings → Bluetooth** (PIN is usually
   `0000` or `1234`). The in-app **Scan / Pair new** buttons do the same thing.
2. Open **Stock → Barcode labels → Bluetooth printer**, grant the Bluetooth
   permission when asked (Android 12+), and select the printer.
3. Open **Printer & label settings**:
   * **Protocol** — start with **ESC/POS raster** (the default), then try **TSPL**
     if the unit prints garbage or nothing. The Atpos E58 command set has not
     been verified against hardware yet; both profiles ship for that reason.
   * **Label width/height** — keep 50 × 25 mm for the stocked roll.
   * **Gap between labels** — the sensor gap, usually 2–3 mm.
   * **Horizontal/Vertical offset** — nudge the artwork up to ±3 mm if the print
     sits off-centre.
   * **Print density** — TSPL only.
4. Press **Test label**. One label is written; no job is recorded, no stock or
   sale is touched. Check position, contrast and that the barcode scans.
5. With TSPL, run the printer's gap calibration (usually hold the feed button
   until it flashes, or send `GAPDETECT`) after loading a roll.

## Scan check

After printing a test label, press **Scan check** on the preview card and scan
the label with the shop's handheld scanner (it types like a keyboard). The
dialog compares the scanned value with the stored barcode and reports
**Matched** or **Mismatch** — it does not assume a scan happened.

## Printing a batch

1. Search by name, SKU or barcode, filter by category, tap products to select.
2. Set copies per product with − / + (1–200). The total label count is on the
   print button.
3. **Preview & print** assigns any missing barcodes, shows the label, then
   **Print N labels**.
4. Progress shows `printed / total`. If the printer fails, the batch stops at
   the honest count and the server job is marked `failed` with that count —
   never `completed`.
5. **Retry remaining** resumes from the first label that did not print, on the
   same job.
6. **History** lists recent jobs with status, printer and counts; an
   interrupted (`started`) job can be reprinted.

## Server contract (migration `20261214000001`)

* `products.barcode` (nullable, unique when present).
* `label_print_jobs` / `label_print_job_items`: printer, protocol, status,
  counts and an item snapshot (name, variant, barcode, price, MRP, copies).
* `ensure_product_barcodes(uuid[])`, `start_label_print_job(jsonb,text,text,text)`,
  `finish_label_print_job(uuid,text,integer,text)` are `SECURITY DEFINER` with
  `search_path = ''` and re-check `current_role() IN ('staff','manager')`.
* RLS: staff/manager `SELECT` on both tables; direct writes are not granted.
* `finish_label_print_job` rejects `completed` unless
  `printed_count = label_count`.
* Printing writes no `inventory_movements`, no order and no sale. This is
  asserted by `supabase/tests/056_barcode_label_printing.sql`.

## Android permissions

Declared in `android/app/src/staff/AndroidManifest.xml` and
`android/app/src/staffPlayUpdates/AndroidManifest.xml`:

* `BLUETOOTH`, `BLUETOOTH_ADMIN` (`maxSdkVersion=30`)
* `BLUETOOTH_SCAN` with `neverForLocation`
* `BLUETOOTH_CONNECT`
* optional `android.hardware.bluetooth` feature

The staff build still requests no location permission. Paired printers connect
and print without location; only pre-Android-12 discovery of *new* devices can
be limited by the missing location permission.

## Debug QA build (no hardware)

Debug builds add two actions to the printer picker. They never appear in release
builds and write nothing to the printer.

* **Use demo printer (debug)** runs the whole workflow against an in-app mock
  that only records command bytes. It proves UI, job accounting and protocol
  encoding; it does **not** prove radio, feed or print quality.
* **Make the next label fail (debug)** makes the next label fail twice: the
  first write fails, the manager's one automatic reconnect is exercised, the
  retry write fails too, and the job is stored as `failed` with the honest
  printed count. Use it to check **Retry remaining**, the failed history row and
  **Reprint** without unplugging hardware.

On a Galaxy A34 debug build against local Supabase (2026-12-14) the following
were exercised this way: selection and per-product counts, preview toggles,
ESC/POS **and** TSPL runs, test label (no job row), completed 5/5 and 2/2
batches, a terminal failure stored as `failed 0/2`, reconnect + **Retry
remaining** moving that job to `completed 2/2`, failed history row with
**Reprint 2 labels**, Scan check matched/mismatch, and Bluetooth permission
denial. No `inventory_movements` and no orders were created by any of it.
Physical printing is still unverified.

## Not yet verified on hardware

No printer, label roll or scanner is attached in the development environment.
Still to confirm on a real Atpos E58:

* which protocol profile it accepts (ESC/POS vs TSPL),
* gap sensing and the `GS FF` / `PRINT` feed behaviour,
* X/Y alignment at the stocked label size,
* density/contrast,
* that the printed Code 128 scans on the shop scanner at arm's length,
* reconnect after the printer sleeps or walks out of range.

The database migration and its pgTAP suite **have** been executed against the local
Supabase stack (migration applied; suite 056 passed 18/18). They have not been applied
to the production project. Physical printing remains unverified — see
`docs/DECISIONS.md` (D-BARCODE).

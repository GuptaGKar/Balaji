# Release notes — customer 1.17 (19)

Upload copy: `play asset/balaji-customer-play-1.17-v19.aab`
SHA-256: `77752c8e05df91643b1169a6cb5fecf5252faac01eec804e7b5205eb886cd2b2`
Baseline: 1.15 (17), uploaded 2026-11-21. Supersedes `RELEASE_NOTES_1.16.md`: the 1.16 (18)
bundle was **never uploaded**, so everything below ships together in one release. Sources:
`docs/DECISIONS.md` entries 2026-11-22 → 2026-12-10 and the working tree that produced this
bundle.

## Play Console — "What's new" (limit 500)

```
Smarter search: any words in any order find the pack you meant.
Product pages now show several photos.
Shopping list: write your list, add it to the basket in one tap.
"Notify me when back in stock" on out-of-stock packs.
On-page tips replace the old walkthrough.
Addresses start from your live location; drag the map to fine-tune.
Delivery is checked against the store's zones.
Fixed: unfavouriting could fail.
Fixed: saving an address could fail with a location error.
```

## Full notes — customer

- **Search that understands word order.** Every word you type must match, in any order:
  "milk amul" and "amul milk" return the same packs, and "amul atta" no longer pulls in every
  Amul product. Matching covers name, pack label, SKU, description and categories, with the
  existing Hindi/English aliases ("doodh" → milk) kept.
- **Multiple photos per product.** The product page shows the cover first, then the rest of the
  gallery with swipe dots; category cards keep using the cover.
- **Shopping-list notepad.** A two-column list (item + quantity) kept on your phone. Quantities
  are parsed exactly — "1 kg" of a 500 g pack means 2 packs — and anything ambiguous is shown as
  a row issue instead of being silently rounded. "Add to basket" sends the whole list in one
  request, and successfully added rows clear so a second tap cannot double your basket.
- **On-page tips.** Each main page points an arrow at the real feature on its first visit after
  you sign in (search, add to cart, Save, checkout, account). The four-page walkthrough is gone;
  Profile → "How to use" replays every tip.
- **Notify me when back in stock.** Out-of-stock packs show a "Notify me" button. When the pack
  becomes buyable, one alert is queued per waiting customer and the subscription is consumed, so
  you can subscribe again next time it runs out. Duplicates, forged rows and alerts on products
  that could never be answered are rejected server-side.
- **Delivery zones are the gate.** An address is deliverable only if its map pin falls inside one
  of the store's drawn delivery zones; with no zones drawn, nothing is deliverable (fail
  closed). PIN-code rows now only affect pricing/lookup, never delivery eligibility.
- **Live location starts the address, and you can refine it.** Tap "Use my current location" to
  begin — that step is required, so an old saved pin or a typed PIN never stands in for where you
  actually are. The map then opens around that fix, and dragging it is **optional**: move the
  crosshair to fine-tune the exact spot and the store re-checks delivery and fees for the point
  you left it on. The caption names which of the two you are looking at ("Live location" vs
  "Adjusted on the map"). Fees and zone decisions remain the server's.
- **Banners are the picture.** The caption bar and "Shop now" pill are removed; the whole banner
  image is tappable.
- **Fixed: saving an address could fail.** The form validated its coordinates before the live
  location was ever attached, so saving could stop with "Set the exact location on the map to
  continue" even after a successful fix — and no address could be saved at all. Validation now
  runs in the right order and explains the actual missing step.
- **Fixed: unfavouriting failed.** Removing a product from Favourites could return HTTP 400 and
  show an error; the filter call is fixed and regression-tested.

## Full notes — management website / staff (not customer-facing)

- Catalogue: editable **Minimum quantity** per product (grams for weighted goods, packs for
  packed), enforced as a multiple of the step size; editing a product no longer overwrites its
  saved minimum, unit label, price basis or low-stock threshold.
- Product image **gallery management**: add/remove ordered photos alongside the cover; saves
  replace the gallery and delete unreferenced storage objects.
- Categories, service areas and settings pages updated to match the zone-gate and gallery
  changes; form schemas tightened.

## Known caveats at upload time

- **Restock push delivery is queued, not delivered.** `send-push` is still undeployed (no Deno
  in this environment); subscriptions and the restock queue are verified end-to-end on hosted,
  but no notification leaves the queue until that function is deployed.
- **Banner artwork still paints "Minimum Order ₹250"** into the image. The owner decided on
  2026-12-08 to leave it until a replacement image is supplied; it is image content, not code.
- **Two catalogue products share the name "Cadbury 5 Star Softer Bar"** (different SKUs). Found
  while verifying restock alerts; a name lookup with `LIMIT 1` picks either. Not fixed here.
- Working tree is uncommitted; Play upload, review and a device run of this bundle are not done.

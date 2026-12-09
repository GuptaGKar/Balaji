# Release notes — customer 1.16 (18)

Upload copy: `play asset/balaji-customer-play-1.16-v18.aab`
SHA-256: `88cd8941b6efa2de3c0ae8dfc005c2c5d786aaada3c517b12c5c51459fc32eda`
Baseline: 1.15 (17), uploaded 2026-11-21. Sources: `docs/DECISIONS.md` entries
2026-11-22 → 2026-12-09 and the current working tree.

## Play Console — "What's new" (452 characters, limit 500)

```
Smarter search: type any words in any order and find the pack you meant.
Product pages now show several photos.
New shopping-list notepad: write your list, then add it to the basket in one tap.
"Notify me when back in stock" on out-of-stock packs.
Handy on-page tips replace the old walkthrough.
Saving an address now uses your live location.
Delivery is checked against the store's delivery zones.
Fixed: removing a product from favourites could fail.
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
- **Live location required to save an address.** A new or edited address needs a fresh fix from
  "Use my current location" during that visit; manual pin placement is gone, the map is
  read-only, and the form explains why Save is disabled. Fees and zone decisions remain the
  server's.
- **Banners are the picture.** The caption bar and "Shop now" pill are removed; the whole banner
  image is tappable.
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
- Working tree is uncommitted; Play upload, review and a device run of this bundle are not done.

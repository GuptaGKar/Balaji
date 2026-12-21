# Feature parity — 2026-12-21

"Web" is the store admin and rider site. Customers order in the Android app; on the web they
can only view and print their bills (`/bills`). Based on reading the code, not on a full
end-to-end run of every row.

| Feature | Customer app | Staff app | Web |
| --- | --- | --- | --- |
| Place, track, cancel an order | Yes | — | — |
| Change items before acceptance | Add, change, remove | Remove unavailable only | Edit items, remove unavailable |
| Status names and order | Same labels | Same labels | Same labels (`lib/order-status.ts`) |
| Accept, prepare, dispatch, assign rider | — | Yes | Yes |
| Dispatch / delivery proof | — | Upload | Upload / view |
| Call, map, copy address | — | Orders and rider screens | Order detail and rider page |
| Customer photo and review | Submits | **Not shown** | Shown |
| Coupons | Apply | Sees code | Create and configure |
| Coupon removed after item removal | **Only sees the new total** | Told | Told |
| Scratch cards, referral | Use | — | Configure |
| Rupees saved | Cart and orders | — | Bill (screen and PDF) |
| Generate / print a bill | Views | — | Yes, including POS |
| Barcode labels | — | Yes | — |
| Stock and prices | — | Adjust | Full catalogue and inventory |
| Store open / closed | Sees | Switch; shows the automatic hours | Settings, hours, automatic open/close |
| Broadcast notifications | Receives | — | Write and send, history |

## Open gaps

1. Staff app does not show the customer's order photo or review.
2. Staff app cannot add or change quantities on an order; web can.
3. The customer is not told why the total rose when a coupon is dropped after item removal.

# Release notes — customer 2.0 (26)

(26) replaces (24) and (25), which should not be uploaded. (25) made the app faster; (26) keeps the place in
the product list when the customer goes back from an item.

Baseline: 1.20 (22), the last version prepared for Google Play.

Needs these on the live server **before** the upload, because the privacy text describes them:
`20261226000001_account_deletion_complete.sql`, `20261226000002_restore_order_hardening.sql` and the
`cleanup-media` Edge Function.

## Play Console — "What's new" (limit 500, this is 499)

```
A new look: new app icon and opening animation.
Easier sign-in on one page, in English or Hindi. The code can fill itself in.
Shorter basket: address, payment and coupon above the slide-to-order button.
Shopping list: paste, type or speak your whole list, and use it again next month.
Deleting your account now also removes your requests, reviews and photos.
Faster, and lists keep their place when you go back.
Fixed: basket pictures disappearing from Home, and photos not loading on weak internet.
```

The referral link and the price for small weights are left out of the text: referrals are switched off
in the shop, and small-weight prices show only on items the owner sets.

## New for Google Play since 1.20

- **Microphone** (`RECORD_AUDIO`): only while the customer speaks a shopping list. The phone's own speech
  service turns it into text; the app and the store never receive the sound.
- **Sign-in SMS:** Google's SMS User Consent box. No SMS permission is requested.

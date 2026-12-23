# Release notes — customer 2.0 (25)

(25) replaces (24): the same app and design, made faster. (24) was prepared but should not be uploaded.

Baseline: 1.20 (22), the last version prepared for Google Play.

Needs these on the live server **before** the upload, because the privacy text describes them:
`20261226000001_account_deletion_complete.sql`, `20261226000002_restore_order_hardening.sql` and the
`cleanup-media` Edge Function.

## Play Console — "What's new" (limit 500, this is 483)

```
A new look: new app icon and opening animation.
Easier sign-in on one page, in English or Hindi. The code can fill itself in.
Shorter basket: address, payment and coupon above the slide-to-order button.
Shopping list: paste, type or speak your whole list, and use it again next month.
Deleting your account now also removes your requests, reviews and photos.
Faster scrolling, search and basket.
Fixed: basket pictures disappearing from Home, and photos not loading on weak internet.
```

The referral link and the price for small weights are left out of the text: referrals are switched off
in the shop, and small-weight prices show only on items the owner sets.

## New for Google Play since 1.20

- **Microphone** (`RECORD_AUDIO`): only while the customer speaks a shopping list. The phone's own speech
  service turns it into text; the app and the store never receive the sound.
- **Sign-in SMS:** Google's SMS User Consent box. No SMS permission is requested.

# Google Play release guide — customer and staff apps

This is the release checklist for `com.balaji.provision` (customer) and
`com.balaji.provision.staff` (staff). It records the built release candidate and
the external steps that must be completed before upload. It is not evidence that
either app has been published or that the backend is production-ready.

## Customer Play distribution (M12, 2026-11-02)

The default customer and staff builds continue to use the direct-APK updater.
The customer Play build is opt-in and uses the same customer application ID:

```bash
cd android
bash gradlew -Pbalaji.play=true :app:assembleCustomerRelease :app:bundleCustomerRelease
```

## Current upload copy — customer 2.0 (26), 2026-12-24

| Item | Value |
|---|---|
| Play upload copy | `play assets/1-app-file/balaji-customer-play-2.0-v26.aab` |
| SHA-256 | `5b68bad0cb90adab5af189efe3575cbdb0326ee7fd514cf04aacdeb7bba09655` |
| Direct-install APK | `releases/balaji-provision-2.0-release.apk` (kept out of git) |
| SHA-256 | `ed08b307a3810fe9b04e3972a6cdd2f6e52e6da154cf895f43f6a5ecd2a8a9e1` |
| Package / version | `com.balaji.provision`, 2.0 (26), target SDK 36, not debuggable |
| Release notes | `docs/RELEASE_NOTES_2.0.md` |
| R8 mappings | `releases/mapping-customer-2.0.txt.gz` (Play), `releases/mapping-customer-2.0-direct.txt.gz` |
| Signatures | upload cert SHA-256 `8a6bc82d…f7d64d` on both APKs; `jarsigner -verify` → `jar verified` |
| Updater isolation | Play APK has no `REQUEST_INSTALL_PACKAGES` |
| Speed profile | inside the bundle (`baseline.prof`), 22,763 lines for the app's own screens |
| Checks | lint 0 errors in both apps; database 73 files, 1,146 checks pass; app tests 682 per app, 0 failed |

Everything for the store page is in `play assets/`; begin with its `START-HERE.md`. Older bundles (1.14 to
2.0 (24)) were removed from that folder on 2026-12-23 and remain in git at `e6586e1` under `play asset/`.

The live server already has the updates this version's privacy text describes. 2.0 (26) was installed over
(24) on a Galaxy A34 on 2026-12-24 without a crash. Not run: Play upload/review. Still to do: put the privacy and account deletion pages
(`play assets/5-privacy-pages/dist`) on a public address, and add a sign-in for Google's reviewer.

## Previous upload copy — customer 1.20 (22), 2026-12-22

| Item | Value |
|---|---|
| Play upload copy | `play asset/balaji-customer-play-1.20-v22.aab` |
| SHA-256 | `f75b90411d1f1c678d7b7cef4c12d2b3b79b54c50d72f9c68822f710d7c6c7f0` |
| Direct-install APK | `releases/balaji-provision-1.20-release.apk` (kept out of git) |
| SHA-256 | `dc0b13c40b4c26cbe1bc64bd7bc770084633ab662fe9b993c6fae1be6f4715ec` |
| Package / version | `com.balaji.provision`, 1.20 (22) |
| Release notes | `docs/RELEASE_NOTES_1.20.md` |
| R8 mappings | `releases/mapping-customer-1.20.txt.gz` (Play), `releases/mapping-customer-1.20-direct.txt.gz` |
| Signatures | upload cert SHA-256 `8a6bc82d…f7d64d` on both APKs; `jarsigner -verify` → `jar verified` |
| Updater isolation | Play APK has no `REQUEST_INSTALL_PACKAGES` and `AppUpdateManager` is absent from its mapping; it is in the direct mapping (`q4.d`) |

Not run: Play upload/review. The direct APK was installed over 1.19 on a Galaxy A34 on 2026-12-22 and
opened without a crash.

## Previous upload copy — customer 1.19 (21), 2026-12-21

| Item | Value |
|---|---|
| Play upload copy | `play asset/balaji-customer-play-1.19-v21.aab` |
| SHA-256 | `e92fe75b45df67655f4779a87119806b02dd1eb01f09421ca8db59fe9cfa7c41` |
| Direct-install APK | `releases/balaji-provision-1.19-release.apk` (kept out of git) |
| SHA-256 | `55d8f5dde394655b52ad3cbb5604c4e0ef89b3d73966db6281968edc6fa90e1a` |
| Package / version | `com.balaji.provision`, 1.19 (21) |
| Release notes | `docs/RELEASE_NOTES_1.19.md` |
| R8 mappings | `releases/mapping-customer-1.19.txt.gz` (Play), `releases/mapping-customer-1.19-direct.txt.gz` |
| Signatures | upload cert SHA-256 `8a6bc82d…f7d64d` on both APKs; `jarsigner -verify` → `jar verified` |
| Updater isolation | Play APK has no `REQUEST_INSTALL_PACKAGES` and `AppUpdateManager` is absent from its mapping; it is in the direct mapping (`p4.d`) |

Not run: Play upload/review.

## Previous upload copy — customer 1.18 (20), 2026-12-21

| Item | Value |
|---|---|
| Play upload copy | `play asset/balaji-customer-play-1.18-v20.aab` |
| SHA-256 | `46052a5cfa6a2d6d14790bcf347dd2660a8cae715aeea3c1f2db2521aee53c0c` |
| Direct-install APK | `releases/balaji-provision-1.18-release.apk` |
| SHA-256 | `f033346193e9f224e0117f8f282d14eacaa199c5c5eb8a121042b36a1fa811f3` |
| Package / version | `com.balaji.provision`, 1.18 (20) |
| Release notes | `docs/RELEASE_NOTES_1.18.md` |
| R8 mappings | `releases/mapping-customer-1.18.txt.gz` (Play), `releases/mapping-customer-1.18-direct.txt.gz` |
| Signatures | upload cert SHA-256 `8a6bc82d…f7d64d` on both APKs; `jarsigner -verify` → `jar verified` |
| Updater isolation | Play APK: PASS. Direct APK: the script reads unminified builds only; `AppUpdateManager` is in the direct mapping (`p4.d`) and absent from the Play mapping |

Not run: Play upload/review. Built from an uncommitted working tree.

## Previous upload copy — customer 1.17 (19), 2026-12-10

The bundle prepared for the next Play upload. It supersedes `balaji-customer-play-1.16-v18.aab`
(2026-12-09), which was **never uploaded**, and `balaji-customer-play-1.15-v17.aab`. 1.17 carries
everything in 1.16 plus the address-location fixes of 2026-12-10.

| Item | Value |
|---|---|
| Upload copy | `play asset/balaji-customer-play-1.17-v19.aab` |
| SHA-256 | `77752c8e05df91643b1169a6cb5fecf5252faac01eec804e7b5205eb886cd2b2` (sidecar written) |
| Package / version | `com.balaji.provision`, 1.17 (19), min 24 / target 36 / compileSdk 36 |
| Release notes | `docs/RELEASE_NOTES_1.17.md` (Play "What's new" is 470 of 500 characters) |
| R8 mapping | `releases/mapping-customer-1.17.txt.gz`, SHA-256 `f9b8ebae6cc0b1fcbbf79e9cf34644b94e2edf1e38262b4da9fada094dcf1042` |
| Updater isolation | decoded AAB manifest: `REQUEST_INSTALL_PACKAGES` count 0, no debuggable flag |
| Signatures | `apksigner verify` with upload cert SHA-256 `8a6bc82d…f7d64d`; `jarsigner -verify` → `jar verified` |

Built with `bash gradlew -Pbalaji.play=true :app:assembleCustomerRelease :app:bundleCustomerRelease`
(BUILD SUCCESSFUL, 9m 4s). `versionCode` 18 → 19 and `versionName` 1.16 → 1.17, because Play
Console rejects a re-used version code and has done so twice in this project.

Not run: Play upload/review, device run of this bundle, Play App Signing/enrolment checks. The
working tree that produced it is still uncommitted. Verification detail is recorded in
`docs/DECISIONS.md` (2026-12-10).

These outputs go under `app/build/play/outputs/`. The Play customer source set
excludes the direct updater and removes `REQUEST_INSTALL_PACKAGES`; Google Play
manages update distribution. This addresses the [Google Play restricted installation permission policy](https://support.google.com/googleplay/android-developer/answer/12085295?hl=en). Staff builds retain the existing direct updater,
including when this property is set. The property also works with the local QA
flag, which writes to `app/build/play-audit/` and retains the isolated backend
and QA identity safeguards. Artifact-level debug checks are in
`scripts/check_android_update_distribution.py`; CI runs them for both channels.

Do not substitute the default customer AAB for the Play AAB: it retains the
updater. The existing installed direct APK and a future Play-signed APK must have
compatible signing certificates and version codes for a data-preserving update.
Play App Signing enrollment, upload-key association, highest version code,
Console import and release runtime behavior require separate verification. No
Play upload or production deployment is implied by the build command.

The older sections below describe historical candidates and their build commands;
they do not establish readiness or describe the Play-specific source set.

## Current release candidate — 1.7 (8)

1.7 is built, signed and verified locally; it has **not** been uploaded to Play or
launched on a device. The 1.6 section below stays as the record of the previous
candidate.

| Item | Customer | Staff |
|---|---|---|
| Package | `com.balaji.provision` | `com.balaji.provision.staff` |
| Version | 1.7 (8) | 1.7 (8) |
| Target / Min SDK | 36 / 24 | 36 / 24 |
| Signed APK | `releases/balaji-provision-1.7-release.apk` | `releases/balaji-staff-1.7-release.apk` |
| AAB | `releases/balaji-provision-1.7-release.aab` | `releases/balaji-staff-1.7-release.aab` |
| R8 mapping | `releases/mapping-customer-1.7.txt.gz` | `releases/mapping-staff-1.7.txt.gz` |
| SHA-256 (APK) | `cb811e7b3927e96a5655400be760f7b9af9a92b03d9d270fcd230a50536565f4` | `cfc3ff7c660532761db0ccc886437e94401209f9270cc5650dd7847e75233582` |

- R8 minification and resource shrinking are enabled again for 1.7 (they had
  been switched off in the working tree). `apksigner verify` passes for both
  APKs (v2 + v3 schemes) with the upload certificate shown below, and
  `jarsigner -verify` reports both AABs as verified.
- The 1.7 AABs have not been uploaded to Play or reviewed. Their SHA-256 values
  and the SKU/version metadata are in `releases/README.md`.
- 1.7 adds the in-app APK updater. A device only receives those updates after
  1.7 has been installed once, because the updater does not exist in 1.6.
- The `/app-updates` dashboard writes `public.app_releases`. That table and
  `get_latest_app_release` come from migration
  `20261027000001_free_delivery_fix_and_app_updates.sql`, and the privilege and
  payload constraints come from
  `20261027000002_app_releases_grants.sql`; both must be applied before the
  dashboard can publish a release.

## Previous release candidate — 1.6 (7)

| Item | Customer | Staff |
|---|---|---|
| Package | `com.balaji.provision` | `com.balaji.provision.staff` |
| Version | 1.6 (7) | 1.6 (7) |
| Target SDK | 36 (Android 16) | 36 (Android 16) |
| Min SDK | 24 | 24 |
| Release AAB | `android/app/build/outputs/bundle/customerRelease/app-customer-release.aab` | `android/app/build/outputs/bundle/staffRelease/app-staff-release.aab` |
| Upload key | `~/.config/balaji/balaji-upload.jks` | same upload key |

- Keystore alias: `balaji-upload`
- Certificate SHA-256:
  `8A:6B:C8:2D:4A:3C:64:00:78:70:FB:D6:40:49:8F:CF:B8:09:DD:50:B9:D2:AB:64:F6:C0:FE:19:85:F7:D6:4D`
- Signing credentials: `android/keystore.properties` (git-ignored). Back up the
  keystore and this file in a secure password manager before the first upload.
- R8 minification and resource shrinking are enabled for release. Test the
  release build, not only debug.
- R8 mapping files: `releases/mapping-customer-1.6.txt.gz` and
  `releases/mapping-staff-1.6.txt.gz` (keep these with the uploaded version for
  crash deobfuscation).
- The staff manifest removes location permissions; only the customer app asks
  for optional location access from the address editor.

## What changed in 1.6

- Category images uploaded by managers now render in the customer Android app.
- Web product management supports pack-size groups while keeping every SKU
  globally unique.
- Staff order details no longer fail because of an invalid `created_at`
  ordering request on `order_items`.
- Staff and managers can remove unavailable items before dispatch with a
  required reason; the server recalculates stock and totals.

Category images and multi-pack groups require the corresponding database
migrations below. Without them the app still runs, but those features stay
dormant or unavailable.

## Build commands

```bash
cd android
bash gradlew :app:bundleCustomerRelease :app:bundleStaffRelease
bash gradlew :app:assembleCustomerRelease :app:assembleStaffRelease
```

The current app versions bundle the legal text, so no web URL is needed to open
privacy, terms or deletion help inside either app. The deployed public domain is
still required in Play Console for the privacy-policy and account-deletion URLs.
(`STORE_WEB_URL` is a reserved build setting and is not consumed by the current
in-app legal screens.)

## Hard blockers before upload

1. **Backend migrations are not applied or verified.** Apply pending migrations
   in timestamp order, especially:
   - `20261023000001_product_variant_grouping.sql`
   - `20261023000002_billing_pos.sql`
   - `20261023000003_account_deletion.sql`
   - `20261023000004_category_images.sql`

   Run `supabase/tests/018_billing_pos.sql`,
   `supabase/tests/019_account_deletion.sql` (19 assertions) and
   `supabase/tests/020_category_images.sql` (3 assertions) against the migrated
   database. Earlier M9/M10 migrations in `supabase/migrations/` may also be
   pending. Product grouping and category-image writes depend on 000001 and
   000004 respectively.
2. **SMS/OTP is not verified.** Customer sign-in depends on Supabase phone auth.
   Configure an SMS provider and test Indian numbers. For Play review, configure
   a Supabase test phone number and fixed OTP; write the exact steps in App
   access.
3. **No public HTTPS web URL.** Deploy the Next.js app, set `APP_BASE_URL`, and
   verify `/privacy`, `/terms` and `/account-deletion` without authentication.
   Enter those URLs in Play Console; the Android apps already bundle the same
   legal text.
4. **Legal review.** Privacy, terms and deletion copy are drafts. Confirm the
   store's legal name, address/contact, retention period, grievance contact and
   applicable Indian consumer/privacy requirements.
5. **Staff test account.** Create a non-production manager account, and ensure
   Play review can reach every staff screen. Never place credentials in git.
6. **Authenticated release QA is incomplete.** The 1.5 signed, minified release
   launched on an API 37 emulator, and the staff privacy screen rendered; the
   1.6 release build has not been launched. The customer authenticated flow,
   address/location, catalogue, quote, COD order, tracking, bills, account
   deletion, staff orders, delivery completion and POS/billing still need a
   clean device/emulator pass. Emulator use was stopped at the owner's request;
   do not claim these flows are verified.
7. **Play Console access and upload key registration.** Upload the first AAB
   manually, enrol Play App Signing, and keep the upload key backed up.

## Play Console setup

### Customer app (`com.balaji.provision`)

- **App name:** Balaji Provision Store
- **Category:** Food & Drink (or Shopping)
- **Country availability:** India initially
- **Ads:** No
- **In-app purchases:** No
- **App access:** All functionality requires login. Provide the test phone number
  and fixed OTP, or a documented reviewer flow.
- **Privacy policy:** `https://<deployed-domain>/privacy`
- **Account deletion:** `https://<deployed-domain>/account-deletion`
- **Data safety:** use `store-assets/play/data-safety.md`
- **Target audience:** 18+; the app is not child-directed.
- **Content rating:** complete the questionnaire truthfully; no ads, gambling,
  violence or user-generated public content.
- **Permissions:** approximate/precise location is optional and used only when
  the customer taps “Use my current location” while saving an address. The app
  works without it. Staff builds do not declare location permission.

### Staff app (`com.balaji.provision.staff`)

- **App name:** Balaji Staff
- **Category:** Business
- **Distribution:** internal testing/closed track or managed Google Play private
  app. This is a staff-only operations app, not a consumer storefront.
- **App access:** provide a manager test login ID and password in Play Console.
- **Privacy policy:** same public URL
- **Ads/in-app purchases:** No
- **Data safety:** use `store-assets/play/data-safety.md`
- The privacy policy is reachable from the staff login screen. Staff accounts do
  not self-delete; a manager or owner removes them on request.

## Store listing assets

- Icon: `store-assets/play/icon-512.png`
- Feature graphic: `store-assets/play/feature-graphic-1024x500.png`
- Listing text: `store-assets/play/listing.md`
- Screenshots: **marketing set not generated yet**. `store-assets/play/qa/`
  contains real login/privacy captures used only for QA; authenticated feature
  screens require a migrated backend and test account. Capture the full set on a
  clean build before submitting. Do not use `UI.png`; it is a design mock, not
  the shipped app.
- Minimum 2 phone screenshots per app; 4–8 recommended. 1080×1920 or higher,
  16:9/9:16, no personal data, no misleading features.

## Tester and rollout notes

- Run an internal testing track first. Verify the Play-signed install, not a
  locally sideloaded debug APK.
- For a new personal Play developer account, complete the closed-testing
  requirement shown in Play Console (currently 12 testers for 14 continuous
  days) before applying for production access. Confirm the current requirement
  in Play Console; do not treat this document as a waiver.
- Upload both AABs separately; they are separate Play listings.
- Keep a copy of the uploaded AAB, its SHA-256 checksum and R8 mapping with the
  release notes. Final candidates, checksums and mappings are already in
  `releases/`.

## Verification commands

```bash
cd web
npm run -s type-check
npm run -s lint
npm run -s build

cd ../android
bash gradlew :app:testCustomerDebugUnitTest :app:testStaffDebugUnitTest
bash gradlew :app:lintCustomerDebug :app:lintStaffDebug
bash gradlew :app:assembleCustomerDebug :app:assembleStaffDebug
bash gradlew :app:bundleCustomerRelease :app:bundleStaffRelease
bash gradlew :app:assembleCustomerRelease :app:assembleStaffRelease
cd .. && bash scripts/check_guards.sh

# Inspect the signed APK
$ANDROID_HOME/build-tools/36.0.0/aapt dump badging \
  android/app/build/outputs/apk/customer/release/app-customer-release.apk | \
  grep -E "package:|sdkVersion|targetSdkVersion"
$ANDROID_HOME/build-tools/36.0.0/apksigner verify --print-certs \
  android/app/build/outputs/apk/customer/release/app-customer-release.apk
```

## Release artifacts and checksums

The final 1.6 candidates are in `releases/`:

```
66f642d5f68b6a9957bdc52877ebf337ea1eddcda53a68b4f6753c10eda4c4b1  balaji-provision-1.6-release.apk
5f2b0dcb072f299b2cba0b108a18db2276c536b550776f0e1d0d34f689d9cd18  balaji-staff-1.6-release.apk
44a0da720416052f71115a00aadd68f7b6377ec759fa6a46ff68ef8bdd410d53  balaji-provision-1.6-release.aab
dba871da0af23c926874ab035c841f4eb46d916dd8169ffbdb653264a3c75cc4  balaji-staff-1.6-release.aab
```

Mappings: `mapping-customer-1.6.txt.gz`, `mapping-staff-1.6.txt.gz` (SHA-256
`8275639416bc1f2df5a3a8c178bf7ca278c73d8377c3fab85ac2b0dd0a1f0cdd` and
`f60319a57b9203daaefc742f28dfb65bae7556283fe093fdf496567d7435ff2b`).
The 1.6 APKs verify with `apksigner`; `aapt` reports versionCode 7, versionName
1.6, min SDK 24 and target SDK 36. The staff APK requests no location, camera
or SMS permission; its manifest contains internet, network state and the app's
own dynamic-receiver permission. The release build has not been run on a device.

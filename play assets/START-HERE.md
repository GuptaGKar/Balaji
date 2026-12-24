# Balaji Provision Store 2.0 — Google Play upload

Everything for the customer app is in this folder. Work through the steps in order.

## Before you upload

- [ ] Install 2.0 (26) on your own phone and place one test order.
- [ ] **Put the privacy pages online.** Upload the `5-privacy-pages/dist` folder to any public web host with
      https. Google needs two addresses: `…/privacy/` and `…/account-deletion/`.
- [ ] Add a test sign-in for Google's reviewer: `4-forms/3-reviewer-sign-in.md`.

## 1. Store page (Grow > Store presence > Store listings)

| Play Console box | File |
|---|---|
| App name | `3-store-listing/1-app-name.txt` |
| Short description | `3-store-listing/2-short-description.txt` |
| Full description | `3-store-listing/3-full-description.txt` |
| App icon | `2-pictures/app-icon-512.png` |
| Feature graphic | `2-pictures/feature-graphic-1024x500.png` |
| Phone screenshots | all 8 in `2-pictures/phone-screenshots`, in number order: one picture for each feature |
| Alt text | `2-pictures/picture-descriptions.txt` |

Tablet screenshots and a video are optional, so they are not included.

## 2. Forms (Policy and programs > App content)

| Form | File |
|---|---|
| Data safety | `4-forms/1-data-safety.md` |
| Everything else, and store settings | `4-forms/2-app-content-answers.md` |
| App access | `4-forms/3-reviewer-sign-in.md` |

## 3. Release

1. Start with **Testing > Internal testing**, then Production.
2. Upload `1-app-file/balaji-customer-play-2.0-v26.aab`. The file that makes crash reports readable is already
   inside it.
3. Paste `3-store-listing/4-whats-new.txt` into the release notes.
4. Install the test version from Google Play on your phone and check sign-in, search and one order.

A personal developer account made recently may first need a closed test: at least 12 testers for 14 days in a row.
Play Console shows this on its Dashboard if it applies to you.

To check the app file is undamaged, run this in `1-app-file`: `sha256sum -c balaji-customer-play-2.0-v26.aab.sha256`

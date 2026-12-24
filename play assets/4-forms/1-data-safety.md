# Data safety — what to choose in Play Console

Play Console → Policy and programs → App content → Data safety. Checked against customer 2.0 (26) on 2026-12-23.

## First questions

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | Yes |
| Is all user data encrypted in transit? | Yes |
| How do users create an account? | Phone number and a one-time code |
| Can users ask for their data to be deleted? | Yes: in the app, and on the account deletion web page |

## Data types: tick these

For every row: **Collected = Yes, Shared = No, Processed only for a moment = No.**

| Group | Type | Required or optional | Why (purpose) |
|---|---|---|---|
| Personal info | Name | Required | App functionality, Account management |
| Personal info | Phone number | Required | App functionality, Account management |
| Personal info | Address | Required | App functionality |
| Personal info | User IDs | Required | App functionality, Account management |
| Financial info | Purchase history | Required | App functionality, **Personalization** (from the day "Recommended for you" is switched on) |
| Location | Approximate location | Optional | App functionality |
| Location | Precise location | Optional | App functionality |
| Photos and videos | Photos | Optional | App functionality |
| App activity | Other user-generated content | Optional | App functionality (item requests, order notes, reviews) |
| Device or other IDs | Device or other IDs | Required | App functionality (order notifications) |

## Data types: leave these unticked

- **User payment info:** cash on delivery only. No card or bank details are taken.
- **Voice or sound recordings:** the microphone is open only while the customer speaks a shopping list. The
  phone's own speech service turns it into text. The app and the store never receive the sound.
- **SMS, contacts, calendar, email, health, web history, installed apps, advertising ID:** not collected.
- **Crash logs and diagnostics:** the app has no crash or analytics SDK.

"Shared" is No because Supabase (database), Firebase (notifications) and the SMS company handle the data only
for the store. Google counts such companies as service providers, not as sharing.

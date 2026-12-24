# A sign-in for Google's reviewer

Google must be able to open the whole app. Real codes go to a phone they do not have, so give them a test number
with a fixed code. **Never write the number and code in this folder: the project is public on GitHub.**

1. Open Supabase → your live project → Authentication → Sign In / Providers → Phone.
2. Under **Test Phone Numbers and OTPs**, add a number you own but do not use for the shop, and a 6-digit code.
   Set the end date a few months ahead. No SMS is sent to a test number.
3. Sign in to the app once with it, and save a name and an address inside your delivery area.
4. In Play Console → App content → App access, add instructions:
   - Name: `Test customer`
   - Username: the test number
   - Password: the 6-digit code
   - Other information: the text below.
5. Remove the test number when you stop publishing updates, because anyone who knows it can sign in.

```
Open the app and enter the test mobile number (India, +91). Tap Get OTP. Enter the 6-digit code given as the
password. No SMS is needed. Then you can browse, add items to the basket and place a cash on delivery order.
To delete the account: Profile > Privacy & account > Delete my account.
```

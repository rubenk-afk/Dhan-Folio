# Lesson 4 · Your first ledger and your next sign-in

## 1. Start the app

Double-click **Start Lesson 4.command** in the project folder. Keep its Terminal window open. On another Mac, follow [the local prerequisites](../auth/README.md) first. Open [Dhan Folio](http://127.0.0.1:8081). Use this same address each time so the browser can find its cookie.

## 2. Verify your identity

Choose **Create account**, enter a fictional email such as `asha@example.invalid`, and choose a throwaway password. Open [the local test inbox](http://127.0.0.1:8025) and enter the latest six-digit code. The launcher captures all lesson email on this Mac. Supabase verifies the code. Spring identifies the user by the Supabase issuer and user ID and opens a PennyPilot session.

## 3. Set up the ledger

Enter a display name and choose your currency. Try **INR**, a bank opening balance of **5000.00** and cash of **250.00**. Select a reimbursement preference and choose whether amounts start hidden. Tap **Create my ledger**. The total should be **₹5,250.00**. Opening balances record what you already own, so recent activity starts empty.

The server checks the amounts, locks your user row and writes the profile and both accounts in one MySQL transaction. A second tap or a retry gets the saved profile. The finance API requires completed setup. An existing user with accounts keeps those accounts and the original INR denomination. Currency stays fixed because the existing ledger stores amounts without exchange rates. The reimbursement preference is saved for future reporting.

## 4. Edit your profile

Choose **Profile**, edit your display name or balance visibility and tap **Save changes**. Open the profile again to check the saved settings. The verified email identifies the login and is displayed read-only. The eye on the dashboard reveals or hides amounts for this visit. The profile setting controls future visits.

## 5. Close and reopen

Close the tab and reopen the same address in the same browser. Then stop the launcher with **Control+C**, wait until it finishes, and start Lesson 4 again. You should see the same ledger. Local MySQL, Supabase identity data and signing keys live under the private `.lesson4` directory inside the project. Keep that directory private. The source ZIP excludes it. Lesson 3 used temporary databases, so a new Lesson 4 installation begins with a fresh account.

Spring issues a 15-minute access token for API calls. The browser keeps that token in memory. An HttpOnly cookie supplies a refresh credential when the app opens or an API call reports an expired token. Android uses Expo SecureStore. Each refresh replaces the previous credential, and the session ends after at most 30 days. Reuse of a spent credential revokes that device session. [Refresh rotation](https://www.rfc-editor.org/rfc/rfc9700.html#section-4.14.2) · [Expo SecureStore](https://docs.expo.dev/versions/latest/sdk/securestore/)

## 6. Try another device or browser

Open a private browser window and choose **Sign in with password**. A correct password triggers a new email challenge. Enter the code. In your first window open **Profile → Show signed-in devices**. Sign out the other session and refresh its dashboard to see access end. **Sign out** ends the current session. On Android, **Enable biometric unlock** adds a local prompt when the app starts and restores the ledger. Enrollment and hardware support depend on the phone. [Expo LocalAuthentication](https://docs.expo.dev/versions/latest/sdk/local-authentication/)

## 7. Recover a password

Select **Forgot password**. Enter the fictional email and a new password, then enter the recovery code. Wait at least 30 seconds between email requests. A successful reset ends existing PennyPilot sessions for that identity. Sign in with the new password and verify the new sign-in code. Your ledger is associated with your user ID and survives the password change. Hosted Supabase needs an email recovery template containing `{{ .Token }}` for this code-entry screen. [Supabase password recovery](https://supabase.com/docs/guides/auth/passwords)

## 8. Follow the code

| Action | API | Implementation |
| --- | --- | --- |
| Load profile | GET `/api/profile` | `backend/src/main/java/com/pennypilot/controller/ProfileController.java` |
| Finish setup | POST `/api/profile/onboarding` | Same controller, `AccountService` and Flyway migration V12 |
| Save settings | PATCH `/api/profile/preferences` | `mobile/ProfileForm.js` sends the editable fields |
| Renew | POST `/api/auth/refresh` | `SessionController.java` and `PersistentSessions.java` |
| Forget this device | POST `/api/auth/forget` | Revokes the credential and clears the web cookie |
| Recover password | POST `/api/auth/supabase/recover` then `/reset` under the same prefix | `SupabaseAuthController.java` and `SupabaseAuthClient.java` |

With Lesson 4 running, open a second Terminal in the project folder and run the following commands. The smoke test creates a fictional user in your local lesson database and waits for Supabase's email cooldown.

```sh
cd mobile
npm test
node tests/persistent-smoke.cjs
```

The launcher is a local development environment. It binds to loopback and enables an HTTP cookie for this local web lesson. For a hosted deployment use HTTPS, leave `APP_LESSON_WEB` disabled, configure the actual frontend origin, and enable `APP_AUTH_PERSISTENT`. The earlier [Supabase setup guide](../auth/README.md) covers provider settings. For an Android development build on a USB-connected phone, forward port 8092 with `adb reverse tcp:8092 tcp:8092`, use `EXPO_PUBLIC_LESSON=4` and rebuild the native app with the installed Expo plugins. Use the Mac inbox to read the code.

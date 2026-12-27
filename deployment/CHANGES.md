# Changes since the Lesson 11 source snapshot

The baseline ZIP and existing preview APK remain unchanged. This working repository has no tracked files/commit history, so this list compares source bytes against `Dhan-Folio-Lesson-11.zip`.

## Modified

- `.gitignore`
- `README.md`
- `backend/src/main/java/com/pennypilot/config/SecurityConfig.java`
- `mobile/App.js`
- `mobile/AuthPanel.js`
- `mobile/BudgetManager.js`
- `mobile/Connected.js`
- `mobile/GroupBook.js`
- `mobile/LedgerManager.js`
- `mobile/MonthlyReport.js`
- `mobile/ProfileForm.js`
- `mobile/RecurringPlans.js`
- `mobile/TabBar.js`
- `mobile/UpiReview.js`
- `mobile/api.js`
- `mobile/app.json`
- `mobile/package-lock.json`
- `mobile/package.json`
- `mobile/ui.js`

## Added

- `amplify.yml`
- `deployment/AMPLIFY_HOSTING.md`
- `learning/appearance.md`
- `mobile/AppearanceSettings.js`
- `mobile/appearanceStorage.js`
- `mobile/appearanceStorage.web.js`
- `mobile/themeTokens.js`
- `mobile/scripts/build-hosting.cjs`
- `mobile/scripts/hosting-config.cjs`
- `mobile/tests/hosting.test.js`
- `mobile/tests/theme.test.js`
- `backend/src/main/java/com/pennypilot/config/WebOrigins.java`
- `backend/src/test/java/com/pennypilot/config/WebOriginsTests.java`

## Restore

Extract the baseline ZIP into a separate folder to compare or resume Lesson 11. Keep any local data and credentials outside version control. To reverse only this work, restore the modified files from that snapshot and remove the added files; do not remove private lesson data or replace the working backend database.

## Behavior outside appearance/hosting

`Connected.js` also handles a failed refresh with no eligible offline cache by returning to sign-in instead of leaving the opening screen active indefinitely. Existing eligible offline restoration remains available. Hosted exports hide local Mailpit/test-inbox guidance; local lesson builds retain it.

## Verification

- 21 JavaScript tests passed.
- 91 Spring/MySQL backend tests passed.
- Production Expo web export and Android/iOS JavaScript exports passed.
- Amplify YAML parsed with appRoot `mobile` and artifact `dist`.
- Built artifacts contained the fictional API origin and no injected private sentinel.
- Browser checks covered both palettes, reload persistence, live System changes, all five practice tabs and a dark transaction form without saving transactions.
- Current localhost preview and exported web entry point returned HTTP 200.
- No cloud resources, deployments or repository publishing occurred; native device/runtime and real hosted authentication checks remain outstanding.

## Native appearance rebuild

A new `Dhan-Folio-Android-Appearance-Preview.apk` was built separately. Its package, ARM64 ABI, versionCode and v2 signing certificate match the earlier preview. The signing key is saved in ignored `.native-build/signing/debug.keystore` during prebuild and restored to regenerated native files; it is not in the source package or Git staging area. The original APK SHA-256 remains `57a8dbec484749c797ab688450a49a410d7e07b18994f77d51277bac5d46b501`. The new APK SHA-256 is `66f1489ed80f2fbfd5fcec435c26d3f6c42687c136022d46cb257a156552bd97`. No phone was attached for installation.

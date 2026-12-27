# Light, Dark and System appearance

Open the app and select **Profile → Settings → Appearance**. The sign-in screen also offers the selector. Light preserves the warm off-white paper grid and brown cards. Dark uses a charcoal paper grid, warm brown cards, cream text and brighter green/error accents. Layout, tabs and financial logic remain the same.

1. `mobile/themeTokens.js` defines both palettes and resolves the preference against the OS theme. Keep semantic roles such as `surface`, `muted`, `danger` and `onCard` together here when changing colors.
2. `mobile/ui.js` extends the existing shared UI module with an appearance context. `AppearanceProvider` wraps the existing app; screens use `useTheme()` to obtain the current styles and colors. Shared Text/TextInput wrappers apply readable default text, placeholder and keyboard colors. Cards, inputs, dividers, tab navigation, chart/status colors and status bars use the resolved palette.
3. `appearanceStorage.web.js` saves `dhan-appearance-v1` in localStorage. The native implementation saves `folio.appearance` with the app's existing SecureStore dependency. The preference is per device, independent of account/sign-out. Removing app data removes it. No database change is needed.
4. Before a preference is loaded, or when none is saved, System is used. `useColorScheme()` subscribes to changes; explicit Light/Dark override it. On native, `Appearance.setColorScheme` also controls system-provided dialogs where supported, while `userInterfaceStyle: automatic` and `expo-system-ui` enable OS theme support. The existing inline dialogs/forms and status bar use the current palette.
5. `AppearanceSettings.js` exposes the three choices, indicates the selected preference and resolved mode, and reports a storage failure. It appears in the connected Profile hub and offline practice Settings, so navigation never needs a separate theme state.

## Try it step by step

1. Use the existing **Start Lesson 11.command** launcher. Choose Dark on sign-in, open the fictional practice ledger, and navigate Home, Activity, Pay, Insights and Profile. Check the brown balance card, inputs and tab labels.
2. In Profile choose Light. The warm paper design should return immediately. Reload the web page; Light should remain selected.
3. Choose System, then change the OS appearance. The app should follow it. Explicit Light or Dark should remain fixed when the OS changes.
4. On a rebuilt native app, repeat this sequence and fully close/reopen the app. Check keyboard, dialogs, status bar, notification permissions and all authenticated reports/forms with fictional test records.

Automated tests verify preference resolution and 4.5:1 contrast for normal text roles on their main surfaces and card text; they also verify a 3:1 dark input-border contrast. This does not claim a complete accessibility audit. Browser tests verified both palettes, Light/Dark reload persistence and live System changes using a temporary browser media emulation that was reset afterward.

The production web export was rebuilt with the themes. Android and iOS JavaScript bundles were exported locally as a compatibility check; this does not install or run an app on a phone. The existing APK was deliberately retained. Rebuild with **Build Android Preview.command** to include the new native plugin and appearance code; see [the native preview guide](android-preview.md). A physical Android/iOS relaunch, native dialog and OS-change check is still required. See [Expo color theme configuration](https://docs.expo.dev/develop/user-interface/color-themes/) for platform settings.

For static frontend hosting, continue with [the Amplify Hosting guide](../deployment/AMPLIFY_HOSTING.md). Local/USB preview settings stay separate from the public HTTPS hosting build.

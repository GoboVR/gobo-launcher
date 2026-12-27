# OpenHome (placeholder name)

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)
[![Platform: Android](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)](#tested-and-not-tested)
[![Language: Kotlin](https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin&logoColor=white)](#tech-stack)
[![AI--assisted: Codebuff](https://img.shields.io/badge/AI--assisted-Codebuff-blue)](#ai-assistance-warning)
[![Last commit](https://img.shields.io/github/last-commit/GoboVR/gobo-launcher)](https://github.com/GoboVR/gobo-launcher/commits/main)

> [!WARNING]
> **AI-assisted.** This project was written with an AI coding assistant (Codebuff) and only lightly reviewed by a human. It has **not yet been run on a phone or emulator**. A launcher is a privileged default app: it draws your home screen, hosts widgets, and starts other apps. The unit tests and build checks below pass, but gestures, widgets, the WebView feed, icon packs, and the default-home flow are unverified on a device. Read the code and test the app in a safe place first: install the debug APK, read the known-limits list, and test it on your own phone before using it as your daily home app. Do not rely on it as your only launcher until you have done that.

A clean, minimal, classic Smart Launcher / AOSP-style home screen for Android. It is free and open source (GPL-3.0), with no ads, no tracking, and no analytics. The app name **OpenHome** is a placeholder; it is easy to rename (see [Rename the app](#rename-the-app)).

Built for Gobo's Samsung Galaxy S25 Ultra (arm64, Android 17 / API 37). It should also work on any Android 8.0+ (API 26+) device.

## Download and install

- Latest release and APK: **https://github.com/GoboVR/gobo-launcher/releases/latest**
- First release: **https://github.com/GoboVR/gobo-launcher/releases/tag/v0.1.0** (`app-debug.apk`)
- This is a **debug-signed** build, not a Play Store or release-signed build. Android will warn about installing an unknown app. Sideloading a launcher this way is normal.
- Install with `adb install -r app-debug.apk`, or copy the APK to the phone and open it with a file manager.
- On first launch the app asks to become the default home app. You can also open **Settings > Apps > Choose default apps > Home app** on the phone and pick OpenHome. After that, press Home and choose OpenHome if Android asks.
- If you later rename the application id, Android treats it as a different app. Uninstall the old one first or expect two icons.

## What works

All features below are implemented in code and the non-UI logic is covered by 57 JVM unit tests. Device behaviour is unverified (see [Tested and not tested](#tested-and-not-tested)).

### 1. Home pages
- Multiple home pages with dot indicators at the bottom.
- A new install starts with **one empty page**, with no forced icons or widgets. The first-run dock seed only fills the dock; home pages stay empty.
- **Long-press an empty part of the home screen > Add empty page.** The new page is completely empty, the pager switches to it, and it stays empty across restarts. Nothing adds icons or widgets to it automatically.
- Long-press an item to select it: drag to move, drag the corner handle to resize a widget, use **Move to page** for apps, **Customize** for widgets that offer settings, **Remove** to delete, and **Done** to leave edit mode.
- Long-press empty home > **Remove this page** (with confirmation when it has items) or **Wallpaper & style**. The last remaining page cannot be removed; removing a page releases its widget ids.
- Page grid supports 4×4, 4×5, 5×5, 5×6 and 6×6. When you shrink the grid, items are packed in reading order; anything that does not fit is moved to new pages appended at the end, so nothing is deleted. Existing empty pages stay empty.
- Grid rules are strict: no two items or widgets may overlap, and nothing may leave the grid. Rejected drops snap back to the saved position.

### 2. Bottom dock and DuckDuckGo search bar
- A bottom dock with the pinned **Apps** button (opens the drawer) and up to **4 app shortcuts**.
- On first run only, the dock is seeded from the apps on the phone using dialer, messaging, browser and camera heuristics (for example Phone, Messages, Samsung Internet, Camera). It is never re-seeded after that.
- Long-press a dock icon to **Open**, **Remove from dock**, or open **App info**. Long-press an app in the drawer and choose **Pin to dock** to add one back.
- A bottom search bar opens a small in-place text field. Pressing Search opens **your default browser** with a plain Android `ACTION_VIEW` intent to:
  `https://duckduckgo.com/?q=<percent-encoded query>`
- There is no bundled browser and no special browser integration. If no browser is installed, a toast says so.
- Both the dock and the search bar can be turned off in Settings. The page indicator also has its own toggle.

### 3. App drawer with categories
- Open it with the dock's **Apps** button, or from the app list. It has a search field, horizontally scrollable category chips, and a grid of apps.
- **Automatic categories** are assigned from Android's declared app category first, then from package/label hints: Games, Shopping, Social, Communication, Media, Productivity, Tools, Finance, Travel, Health, News, and Other.
- **Uncategorized apps** land in **Other**, and **All** always shows every non-hidden app, so nothing disappears.
- **Manual categories** are created by you. An app can belong to any number of manual categories at the same time as its automatic category. Manual categories show as chips even when empty.
- **All category names are editable.** Long-press an app in the drawer and use **Automatic category…** to move it to another automatic category (choose **Other** to make it uncategorized). Rename automatic categories and manual categories in **Settings > Manage categories > pencil icon**. Names are trimmed, limited to 40 characters, and must be unique across automatic and manual categories; setting an automatic category back to its built-in name removes the custom name.
- **Categories can be reordered** with the up/down arrows in **Manage categories**, for automatic and manual categories alike.
- **Move apps between categories:**
  - Automatic category: long-press an app > **Automatic category…** > pick a category.
  - Manual categories: long-press an app > **Edit manual categories…** and tick any number of categories, or open a manual category's row in **Manage categories** to pick apps with checkboxes.
  - Long-press an app > **New category and add…** creates a manual category and adds the app in one step.
- Manual categories can be deleted without deleting apps. Hide apps in **Settings > Hide apps**; hidden apps are removed from the drawer and search, but stay on the home screen and dock if already there.
- Chip labels, selection colours and app icon size follow the launcher's theme and icon-size setting. Drawer grid columns adapt to screen width (4, 5 or 6).

### 4. Icon packs
- **Standard third-party packs (legacy/ADW-style `appfilter.xml` packs)** are supported.
  - The launcher discovers packs through these intents: `org.adw.launcher.THEMES`, `org.adw.ActivityStarter.THEMES`, `com.novalauncher.THEME`, `com.teslacoilsw.launcher.THEME`, `com.gau.go.launcherex.theme`, `com.anddoes.launcher.THEME`, plus any installed app that exposes `appfilter.xml`.
  - It reads `appfilter.xml` from `res/xml`, `res/raw` and `assets` and resolves drawable names from the pack's resources.
  - Supported tags: `item component="ComponentInfo{pkg/activity}" drawable="name"`, `iconback`, `iconupon`, `iconmask`, and `scale factor`. `imgN` back images are sorted numerically. For an app with no explicit mapping, an `iconback` image is drawn behind the app's own icon (with the pack's `scale`, `iconmask` and `iconupon` when present).
  - Choose a pack in **Settings > Icon pack**; choosing **System icons** removes it. The current pack is stored in launcher preferences.
- **Icon Pack Studio (IPS):** researched, implemented as far as the public interfaces allow.
  - IPS has **no public icon-pack API** for launchers. Its in-app packs use Smart Launcher's private format. No root-free way exists for another launcher to read an IPS pack that stays inside IPS/Smart Launcher.
  - The supported path is IPS's own APK export: **Icon Pack Studio Universal** (or IPS plus the IPS Exporter plugin) builds a conventional icon-pack APK with `appfilter.xml`. Once that APK is installed, OpenHome lists it like any other pack and can apply it.
  - The **Icon Pack** screen links to IPS Universal and opens the IPS app if installed. OpenHome declares visibility of `ginlemon.iconpackstudio`.
  - **What does not work:** applying an IPS pack that has not been exported to an APK; reading Smart Launcher's private IPS files; IPS's newer Android adaptive-icon-only output if it lacks the classic `appfilter.xml`/drawable layout; per-icon editing; themed/Material You icons; vector/adaptive icon layers; and packs that only use the `appfilter` provider API without a parseable XML file. Unmapped apps show the pack's `iconback` if one exists, otherwise the app's own icon.
- Sources: [IPS FAQ for launcher developers](https://docs.smartlauncher.net/products/iconpackstudiofaq/faq-for-launcher-developers), [IPS Universal](https://www.iconpackstudio.com/ips-universal/), [IPS Exporter](https://www.iconpackstudio.com/ips-exporter), [Lawnchair icon-pack notes](https://docs.lawnchair.app/developers/concepts/icon-packs).

### 5. Widgets
- Uses the standard Android `AppWidgetHost` / `AppWidgetManager` APIs; no root and no privileged permission.
- **Long-press an empty part of the home screen > Add widget** (also in the home menu). A bottom-sheet picker lists installed widget providers, sorted by name. Picking one allocates a host id and asks Android for bind permission using `ACTION_APPWIDGET_BIND` the first time.
- Placement: the first free rectangle on the current page is chosen from the widget's minimum size. If it does not fit, a toast says to add an empty page; nothing is added or forced onto another page.
- If the provider has a configure activity, it opens immediately after adding.
- **Move:** long-press the widget, then drag it. **Resize:** long-press it and drag the corner handle, respecting the provider's minimum resize size. **Customize:** long-press a widget and press **Customize** in the edit toolbar when the provider offers settings. **Remove:** long-press > **Remove**; this releases the host id.
- Widget updates and provider changes refresh the home screen. Host widget ids that are no longer in launcher state are pruned on startup.
- Widgets are persisted by id in launcher state. Android keeps the widget bindings; a launcher restart does not unbind them.
- **Limits:** the picker shows the provider icon and label, not a live preview thumbnail; widgets snap to the launcher grid rather than pixel-perfect native sizes; overlapping/resizing into occupied cells is rejected; stacked widgets are not supported; external apps' widget pin requests (`ACTION_APPWIDGET_PIN_REQUEST`) are not handled; a widget whose provider was uninstalled shows "Widget not available" until removed; widgets that do not support resizing keep their initial span.

### 6. Swipe-left Google News feed
- Swiping left from the first home page goes to a feed page placed before page 1. The bottom dock and search bar are hidden on that page. Swiping right or pressing Back returns to the first home page.
- **Research result:** Google Discover has no public API for third-party launchers. Native "bridge" integrations that hooked the Google app broke when the Google app updated (17.82+ in December 2026). There is no root-free, reliable way to embed real Discover in a third-party launcher. See [Android Authority on the Discover bridge breakage](https://www.androidauthority.com/google-discover-third-party-launchers-3747198), [Smart Launcher's bridge page](https://smartlauncher.net/bridge), and [Lawnchair release notes](https://github.com/LawnchairLauncher/lawnchair/releases).
- **Chosen fallback:** an embedded Android WebView loads mobile **https://news.google.com/**. The WebView is created lazily and loads only when the feed page is first shown. Links to non-Google domains open in the default browser. An **Open in browser** button opens the current page in the browser, and a Retry button appears when loading fails.
- **Limits:** this is the Google News web page, not Discover; it is not personalised through your Google app; it needs an internet connection; Google sign-in/consent or cookie prompts may appear in the WebView; theme and font may not match the launcher; it uses extra memory while alive. Turn the feed off in **Settings > Google News feed** and the page is removed from the pager.
- The app requests only the `INTERNET` permission, for this WebView. No trackers, ads, analytics SDKs or crash reporters are included.

### 7. Settings and look
- **Home screen:** grid size, icon size (40–64 dp choices; stored limits 36–72 dp), show dock, show search bar, show page indicator.
- **App drawer:** Manage categories (automatic + manual; reorder, rename, pick apps, delete manual, create new), Hide apps.
- **Icons:** Icon pack with system/pack choice and IPS guidance.
- **News feed:** Google News feed toggle.
- **Appearance:** System / Light / Dark theme. The launcher uses Material 3 dynamic-free colours (calm blue-grey primary, neutral surfaces), edge-to-edge drawing over the wallpaper, a minimal home with an icon grid and clean labels, and no large clock/search widgets forced onto the home screen.
- **Home app:** "Ask to set as default home" toggle and "Set as default home now" using `RoleManager` on Android 10+ and Home settings on older versions.
- **About:** app name, version, license and the no-ads/no-tracking statement.

## What does not work (known limits)

- **No on-device testing yet.** The APK builds and JVM tests pass, but no emulator or phone was available here. UI flows are unverified on hardware.
- **Google Discover is not available.** Only the Google News web feed fallback works (see above).
- **Icon Pack Studio packs need an exported APK.** IPS's private format cannot be read; no root-free workaround exists.
- Legacy/ADW icon packs only: no adaptive-icon layer parsing, no themed icons, no icon-pack `appfilter` provider API, no per-app icon override.
- The dock holds 4 apps plus the pinned Apps button. It cannot scroll or hold more.
- Categories are inclusive: an app keeps its automatic category while it is also in manual categories. Moving an app to another automatic category stores an override keyed by its package/activity; if an app update changes its launcher activity, the override may stop matching and the app falls back to automatic classification.
- Widgets have no preview thumbnails in the picker, no true pixel resize, and no stacking. Some widgets ignore resize requests by design.
- Feed WebView does not share cookies with Google or the default browser in a controllable way; Google pages may ask for consent each time and the WebView's appearance is controlled by Google.
- Debug APK only: debug signing, no release signing config, no CI, no signed release build, no fastlane/F-Droid metadata.
- No translations, no landscape-specific layouts, no tablet-specific layout, no backup/restore screen, no search provider for other apps, no notification badges.
- Only JVM unit tests exist; there are no instrumented tests.

## Tested and not tested

Checks actually run in this workspace:

- `./gradlew testDebugUnitTest`: **57 tests, 0 failures, 0 errors**. Test classes cover search URLs, category classification, drawer tabs/filtering, grid placement/reflow, widget sizing, the dock picker, icon-pack XML parsing, and repository persistence/operations (including empty pages, grid shrink overflow, dock capacity, settings, hidden apps, manual categories, automatic-category names/overrides, corrupt JSON recovery).
- `./gradlew assembleDebug`: **BUILD SUCCESSFUL**, APK at `app/build/outputs/apk/debug/app-debug.apk` (about 6.5 MB).
- `aapt2 dump badging`: package `org.gobovr.openhome`, versionName `0.1.0`, minSdk 26, targetSdk 37, label `OpenHome`, launchable activity `org.gobovr.openhome.MainActivity`, only the `INTERNET` permission plus AndroidX's internal receiver permission.
- `apksigner verify`: verifies with APK Signature Scheme v2 using the standard Android Debug certificate.

Not tested here: launching on a device or emulator, touch gestures (drag/resize/long-press), widget binding and live widget updates, WebView rendering of Google News, real icon packs, default-home role flow, keyboard/IME insets, accessibility, rotation, multi-window, Samsung One UI specific behaviour, and battery/performance. These need a real-device pass.

## Build from source

Requirements: JDK 17, Android SDK Platform 37, Build-Tools 36.0.0, and network access on the first Gradle run. The Gradle wrapper is Gradle 9.6.0; Android Gradle Plugin 9.5.3 uses built-in Kotlin (the `org.jetbrains.kotlin.android` plugin is intentionally not applied).

```bash
# Point Gradle at your SDK. Either create local.properties with sdk.dir=... or export ANDROID_HOME.
./gradlew testDebugUnitTest
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`local.properties` is intentionally not committed. The build is:

- Kotlin, `minSdk = 26`, `compileSdk = 37`, `targetSdk = 37`, version `0.1.0`.
- Dependencies: AndroidX Core KTX 1.17.0, AppCompat 1.7.1, Material 1.13.0, Activity 1.11.0, RecyclerView 1.4.0, ViewPager2 1.1.0. JVM tests: JUnit 4.13.2 and `org.json` (test only).
- No compiler plugins, no annotation processors, no coroutines/lifecycle/preference libraries, no analytics or ad libraries. State is persisted as hand-written JSON via `org.json`.

### Tech stack

| Layer | Choice |
| --- | --- |
| Language | Kotlin |
| UI | XML layouts + View-based Material 3 (`Theme.Material3.DayNight.NoActionBar`), custom `HomePageView`, `ViewPager2` |
| Min / target SDK | 26 / 37 |
| Build | Gradle 9.6.0 wrapper, AGP 9.5.3, built-in Kotlin, JDK 17 |
| Persistence | `SharedPreferences` JSON (`launcher_state_v1`) |
| Permissions | `INTERNET` only (optional feed WebView) |

### Rename the app

1. Edit `gradle.properties`:
   - `LAUNCHER_APP_NAME=YourName` changes the app label everywhere (launcher icon label, Settings About row, default-home prompt). No code changes are needed.
   - Optionally change `LAUNCHER_APPLICATION_ID=org.gobovr.openhome` to a new application id. This changes the installed Android package id and creates a separate app; uninstall the old one.
2. Rebuild: `./gradlew assembleDebug`.
3. The Kotlin package/namespace (`org.gobovr.openhome`) and the Gradle project name (`gobo-launcher`) are separate from the display name. Renaming them is optional and is a normal IDE/package refactor; nothing in the UI hard-codes "OpenHome" except the default value in `gradle.properties`.

## Architecture

```
app/src/main/java/org/gobovr/openhome/
  LauncherApp.kt            Application, ThemeManager, repository/catalog access
  BaseActivity.kt           edge-to-edge insets, theme/app compat base
  MainActivity.kt           pager, dock, search, feed toggle, edit toolbar, widget host, default-home prompt
  DrawerActivity.kt         drawer grid, chips, search, app long-press menu
  SettingsActivity.kt       settings list and dialogs
  CategoriesActivity.kt     category list: reorder, rename, delete, open manual picker
  CategoryAppsActivity.kt   checkbox picker for a manual category
  HiddenAppsActivity.kt     hide/unhide apps
  IconPackActivity.kt       icon-pack list, system icons, IPS guidance
  apps/AppCatalog.kt        launcher-app query, label/icon/category, icon-pack resolution
  core/                     pure JVM-testable logic: GridLayoutHelper, WidgetSizing, DrawerModel,
                            CategoryOrder, CategoryClassifier, SearchUrls, DefaultDockPicker, AutoCategory
  data/                     Models, LauncherJson, LauncherRepository, storage adapters
  icons/                    IconPackParser (XML), IconPackManager (discovery/loading), ThemedIconDrawable
  ui/                       HomePageView (grid, drag, resize, gestures), HomePagerAdapter, FeedPageView
                            (WebView feed), ShortcutView, Dialogs, Ui helpers
app/src/test/java/...       57 JVM unit tests
```

- **State ownership:** `LauncherRepository` owns persisted state and the in-memory `currentPage`. Changes are sanitised, saved as JSON and broadcast to listeners. `MainActivity.renderAll()` renders from repository state; the pager index is derived as `feedOffset + currentHomePage`.
- **First-render rule:** before the adapter has submitted pages, `ViewPager2.currentItem` is 0 but there is no feed yet. `MainActivity` tracks `hasRendered` so the first render always targets the home page; index 0 only means the feed after a render and only while the feed is enabled.
- **Empty-page guarantee:** pages are explicit `HomePage(items = emptyList())` records. Nothing in the repository or adapter fills pages; only user actions add items, and grid reflow keeps empty pages in place.
- **Pager layout:** index 0 is the feed when `showFeed` is true, then home pages. `HomePagerAdapter.feedOffset` is 1 or 0. Turning the feed off removes the page and re-targets the current home page.
- **No root, no privileged permissions.** Widgets use `AppWidgetHost`; default home uses the `ROLE_HOME` request; icon packs are read from installed apps' resources; the feed is a normal `WebView`.
- **Privacy:** all launcher data stays in app-private `SharedPreferences`. The only network traffic is the WebView loading `news.google.com` (when the feed is opened) and any links you choose to open in your browser. There are no ads, trackers or analytics. Android backup is enabled (`allowBackup="true"`), so launcher state may be included in device backups; set it to `false` in the manifest if you do not want that.

## Bugs found and fixed in depth

The first full compile failed with nine Kotlin errors, and the first test run had five failures. Four were wrong test expectations; one was a real edge-case bug. A later static audit found runtime defects that were then fixed before the first commit. Everything below is on this first commit.

1. **Compile errors (fixed before any APK existed).**
   - `IconPackManager` / `MainActivity` code called `LauncherRepository.setCurrentPage(...)`, which did not exist. Added a clamping setter that keeps `currentPage` inside the page list.
   - `IconPackActivity` assigned `cardBackgroundColor = <Int>` inside `MaterialCardView.apply {}`. In Kotlin this resolves to the read-only `ColorStateList` getter, not the `setCardBackgroundColor(int)` overload, giving `'val' cannot be reassigned` and a `ColorStateList` type mismatch. Fixed by calling `setCardBackgroundColor(ColorStateList.valueOf(color))` and `setBackgroundTintList(...)` explicitly.
   - `AppWidgetProviderInfo.loadIcon(context)` was called with one argument; Android's API needs the density too. Fixed with `loadIcon(context, resources.displayMetrics.densityDpi)`.
   - `MaterialR.attr.colorPrimary` does not exist in Material Components' own `R` (the attribute comes from AppCompat), so `Ui.colorPrimary` failed. Switched to `androidx.appcompat.R.attr.colorPrimary`.
   - `AppCatalog`'s default icon expression could be `Drawable?`; added a `ColorDrawable(Color.GRAY)` final fallback so icons are never null.
   - A leftover unused helper in `LauncherApp.kt` referenced a non-existent `ContextCompat.COLOR_DEFAULT`. Removed the helper and unused import.

2. **Missing launcher entry point and widget-provider visibility (manifest).**
   - The app had only a `HOME`/`DEFAULT` intent filter. Android's app list therefore had no **Open** entry, and the default-home prompt could not be reached until the system home chooser picked it. Added a `MAIN`/`LAUNCHER` filter on `MainActivity` too.
   - Android 11+ package visibility hides widget providers whose packages do not match a `<queries>` rule. `installedProviders` could therefore return fewer widgets than the phone has. Added an `<intent>` query for `android.appwidget.action.APPWIDGET_UPDATE`.

3. **The first render landed on the Google News feed instead of the first home page.**
   - `MainActivity.renderAll()` computed `onFeed` from `pager.currentItem == 0`. Before the adapter has submitted its pages, `ViewPager2.currentItem` is 0 by default. On first launch and after activity recreation that made `renderAll()` believe the feed was showing, so it targeted index 0 (the feed) and "restore" opened News instead of the home screen.
   - Fixed with a `hasRendered` flag. The first render always treats the target as a home page (`currentHomePage + feedOffset`); after a render, index 0 means the feed only when the feed is enabled in both settings and adapter and the pager is actually at 0. Turning the feed off while on a home page also now re-targets the correct shifted index.

4. **"Add empty page" did not switch to the new page.**
   - `LauncherRepository.addEmptyPage()` called `update {}`, which notified `MainActivity` listeners while `currentPage` still held the old index, and only then set `currentPage` to the new page. `renderAll()` read the old page, so the pager stayed where it was, and the next app added from the drawer went to the new page out of sight.
   - Fixed by updating `currentPage` **before** notifying listeners in `addEmptyPage()` and adjusting it before notifying in `removePage()`. `update()` still clamps it to the valid page range. Now the render triggered by the repository change moves the pager to the new empty page, and the page indicator follows. Covered by the repository test `emptyPagesStayEmptyAcrossRestarts` and existing navigation code.

5. **A deleted or stale manual category tab showed an empty drawer.**
   - `DrawerModel.filterApps` looked up the category id for a manual tab and used `?: emptySet()`. If the category had been deleted while that tab was selected (or an old tab id was passed), the drawer filtered every app out. This was found when a unit test failed (`expected <[Browser]> but was <[]>`).
   - Fixed: a missing manual category now falls back to all visible (non-hidden, query-filtered) apps. `DrawerActivity` also resets an invalid selected tab id to **All**, so the drawer never gets stuck on an empty screen.

6. **Tests with wrong expectations (fixed in tests, not by weakening behaviour).**
   - `findFreeRectScansRowsThenColumns…` assumed a 2×2 block would skip to row 1 when cells (0,0) and (1,0) were taken. But a 2×2 block fits at (2,0); the helper was right. The test now checks both cases: (2,0) with two occupied cells and (0,1) when row 0 is completely full.
   - `reflowKeepsEmptyPages…` expected two appended pages for 25 items in a 4×4 grid. Page 1 keeps 16, page 2 stays empty, and only **one** new page is appended for the remaining 9 items (3 pages total). Fixed expected count.
   - `reflowClampsWidgetSpans…` expected a clamped 4×3 widget to move to x=1 beside an icon at (0,0). The free-rect scan correctly places it at (0,1) spanning all four columns below the icon; fixed expected coordinates.
   - `moveItemToPageFindsRoomOrFails…` filled the target page before trying the successful move, so the first move rightly failed. The test now adds and moves the first item into an empty page, fills the page to 16 cells, then checks that a second move is rejected without losing the item.

7. **Edge-to-edge keyboard overlap in the drawer and category picker.**
   - All screens draw edge-to-edge (`decorFitsSystemWindows = false`). `DrawerActivity` and `CategoryAppsActivity` contain search fields but applied only system-bar padding, so on Android 15+ the soft keyboard could cover lower results because `adjustResize` does not resize when the window is edge-to-edge. Both now call `applyInsets(root, handleIme = true)`, which pads the bottom by the larger of the navigation bar and IME height. `MainActivity` already did this.

8. **Feed WebView host allowlist accepted lookalike domains.**
   - `FeedPageView.isGoogleHost` kept URLs inside the WebView when the host started with `google.` or contained `.google.`. That would also keep a domain such as `google.evil.example` in the WebView instead of opening it in the browser.
   - Replaced with strict checks: exact Google domains and subdomains, a regex limited to `google.<2–3-letter TLD>` optionally followed by a two-letter country part (so `google.co.uk`/`google.com.au` work), plus exact/suffix checks for `googleusercontent.com`, `gstatic.com`, `youtube.com`, `youtu.be` and `ggpht.com`.

9. **Home and dock shortcuts were hidden from TalkBack.**
   - `ShortcutView` set `importantForAccessibility = NO` on the shortcut root, overriding the content descriptions set by `MainActivity` and the dock. Removed that; only the decorative icon remains hidden, so the clickable shortcut and its label/content description are reachable by accessibility services.

10. **Automatic categories were read-only (feature gap closed).**
    - The first implementation only allowed editing names and memberships for manual categories. Automatic categories now support custom names and per-app reassignment to another automatic category (including **Other** for uncategorized). Names and overrides are stored in launcher settings JSON, validated on load and save, and covered by new repository and drawer-model tests. Duplicate names across automatic and manual categories are rejected; setting an automatic category back to its default name removes the override.

11. **Grid shrink versus deletion.**
    - Reflow never deletes items. When the grid shrinks, each page is repacked in (y, x, id) order with spans clamped to the new grid; overflow goes to newly appended pages at the end. Empty pages are preserved rather than used for overflow. A 25-item 5×5 page with a following empty page becomes 16 items + empty page + 9-item overflow page on a 4×4 grid. This behaviour is tested at both the helper and repository levels, including persistence after reload.

12. **Dock and widget safety.**
    - The dock is seeded only once (`dockSeeded` flag) and never exceeds four app keys; duplicates and blank keys are removed on load. Widget ids are unique across pages; adding a widget checks page bounds, overlap and duplicate host ids. On corrupt storage the repository falls back to defaults instead of crashing; on overlapping or duplicate-id items loaded from storage it repairs ids and repacks pages. Tests cover these paths.

## AI assistance warning

This codebase was written with AI assistance (Codebuff). AI can produce plausible-looking code with subtle mistakes, especially in Android UI, widget hosting, and WebView/security behaviour. Treat this repository as a reviewed-but-untested first version: read the diff, run the tests, install the APK, and exercise every feature on your phone before trusting it as your default launcher. Bug reports and patches are welcome.

## Credits and license

- License: **GNU General Public License v3.0** (see [LICENSE](LICENSE)).
- Built with Kotlin, AndroidX and Material Components for Android (Apache-2.0).
- Icon-pack and Discover research sources are linked in the relevant sections above.
- Generated with AI assistance from Codebuff for GoboVR.

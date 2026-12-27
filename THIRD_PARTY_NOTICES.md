# Third-party notices

OpenHome is licensed under **GNU GPL-3.0** (see [LICENSE](LICENSE)).
The feed bridge code included here is compatible with GPL-3.0: the Apache-2.0
material below is included under the Apache License 2.0, whose notice and
license terms are preserved here and in [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt).
Apache-2.0 code can be combined with GPL-3.0 code in a GPL-3.0 work; the combined
work remains under GPL-3.0.

## Lawnchair

- Project: https://github.com/LawnchairLauncher/lawnchair
- License: Apache License 2.0 (`LICENSE.txt` in the Lawnchair repository).
- Copyright: Copyright 2024 Lawnchair; Copyright 2005-2008 The Android Open Source Project.
- Used: the launcher-side Google feed bridge approach and AIDL declarations. OpenHome's
  `DiscoverOverlayClient` and the AIDL files under `app/src/main/aidl/` are adapted from
  Lawnchair's `FeedBridge.kt`, `LauncherClient`, `LauncherClientBridge`, `BaseClientService`,
  `OverlayCallbackImpl`, and its `aidl/` declarations. No Lawnchair UI code is bundled.

## Discover Relay (Shizuku)

- Project: https://github.com/nazmasterx/discover-relay-shizuku
- License: Apache License 2.0 (`LICENSE` in the Discover Relay repository).
- Copyright: nazmasterx and Discover Relay contributors.
- Used: the AIDL Bridge protocol compatibility details and the Shizuku relay design were
  studied to make OpenHome talk to Discover Relay. OpenHome does **not** bundle, download or
  auto-install Discover Relay. The user installs it separately if they choose it as the Feed
  provider.

## AIDL Bridge

- Project: https://github.com/amirzaidi/AIDLBridge
- License: none declared in the upstream repository at the time of writing (no license file).
- Used: no source code is copied. OpenHome only speaks the same public AIDL Bridge wire
  protocol (`amirz.aidlbridge.IBridge` and `IBridgeCallback`), for compatibility, when the
  user explicitly selects AIDL Bridge or another installed bridge.

## Lawnfeed 4

- Project: https://github.com/LawnchairLauncher/lawnfeed
- License: none declared in the upstream repository at the time of writing (no license file).
- Used: no source code is copied. OpenHome only binds the standard overlay service protocol
  when the user explicitly selects Lawnfeed 4 as the Feed provider.

## AndroidX, Material Components and other libraries

Kotlin, AndroidX and Material Components for Android are used under their respective
licenses (Apache-2.0 and others). See the dependency metadata and license files in the
Gradle cache for details.

## Apache License 2.0

A copy of the Apache License, Version 2.0 is in [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt).

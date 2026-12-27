// From LawnchairLauncher/lawnchair (aidl/com/google/android/libraries/launcherclient/ILauncherOverlayCallback.aidl).
// Copyright 2024 Lawnchair and The Android Open Source Project. Licensed under Apache-2.0;
// see THIRD_PARTY_NOTICES.md.
package com.google.android.libraries.launcherclient;

interface ILauncherOverlayCallback {

    oneway void overlayScrollChanged(float progress);

    oneway void overlayStatusChanged(int status);

}

// From LawnchairLauncher/lawnchair (aidl/amirz/aidlbridge/IBridgeCallback.aidl).
// Copyright 2024 Lawnchair. Licensed under Apache-2.0; see THIRD_PARTY_NOTICES.md.
package amirz.aidlbridge;

interface IBridgeCallback {
    oneway void onServiceConnected(in ComponentName name, in IBinder service);

    oneway void onServiceDisconnected(in ComponentName name);
}

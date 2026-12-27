// From LawnchairLauncher/lawnchair (aidl/amirz/aidlbridge/IBridge.aidl).
// Copyright 2024 Lawnchair. Licensed under Apache-2.0; see THIRD_PARTY_NOTICES.md.
package amirz.aidlbridge;

import amirz.aidlbridge.IBridgeCallback;

interface IBridge {
    oneway void bindService(in IBridgeCallback cb, in int flags);
}

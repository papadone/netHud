package com.nethud.app;

import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;

public class NetworkWatcher extends ConnectivityManager.NetworkCallback {

    private final NetworkDirtyListener owner;

    public NetworkWatcher(NetworkDirtyListener owner) {
        this.owner = owner;
    }

    @Override
    public void onAvailable(Network network) {
        owner.markNetworkDirty();
    }

    @Override
    public void onLost(Network network) {
        owner.markNetworkDirty();
    }

    @Override
    public void onCapabilitiesChanged(
            Network network,
            NetworkCapabilities capabilities) {

        owner.markNetworkDirty();
    }

    @Override
    public void onLinkPropertiesChanged(
            Network network,
            LinkProperties linkProperties) {

        owner.markNetworkDirty();
    }
}

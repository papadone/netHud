package com.nethud.app;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** SystemUI binds while visible. Listening must never acquire a monitor. */
public final class MonitoringTile extends TileService implements Runnable {
    private boolean listening;

    @Override public void onStartListening() {
        super.onStartListening();
        listening = true;
        NetMonitor.listen(this);
        run();
    }

    @Override public void onStopListening() {
        detach();
        super.onStopListening();
    }

    @Override public void onTileRemoved() {
        detach();
        super.onTileRemoved();
    }

    @Override public void onDestroy() {
        detach();
        super.onDestroy();
    }

    private void detach() {
        listening = false;
        NetMonitor.unlisten(this);
    }

    @Override public void onClick() {
        super.onClick();
        MonitoringControl.toggle(this);
    }

    @Override public void run() {
        if (!listening) return;
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setLabel(getString(R.string.app_name));
        boolean measuring = NetMonitor.isMeasuring();
        tile.setState(measuring ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setSubtitle(getString(measuring ? R.string.tile_on : R.string.tile_off));
        tile.updateTile();
    }
}

package org.lumirage;

import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public class PanelsTile extends TileService {
    @Override public void onStartListening() { refresh(); }

    @Override
    public void onClick() {
        boolean dual = !Store.bool(this, Const.K_DUAL_SHADE, false);
        Store.put(this, Const.K_DUAL_SHADE, dual ? "1" : "0");
        Bundle b = new Bundle();
        b.putBoolean("on", dual);
        Store.command(this, Const.CMD_DUAL_SHADE, b);
        refresh();
    }

    private void refresh() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean dual = Store.bool(this, Const.K_DUAL_SHADE, false);
        t.setState(dual ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel(org.lumirage.common.L.t("Panele", "Panels"));
        t.setSubtitle(dual ? org.lumirage.common.L.t("Rozdzielone", "Separate") : org.lumirage.common.L.t("Połączone", "Combined"));
        t.setIcon(Icon.createWithResource(this, R.drawable.ic_qs_panels));
        t.updateTile();
    }
}

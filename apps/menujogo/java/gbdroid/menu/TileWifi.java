package gbdroid.menu;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Ajuste rapido: Wi-Fi em repouso profundo (o menu.sh le o arquivo que o Perfil grava). */
public class TileWifi extends TileService {
    @Override public void onStartListening() { super.onStartListening(); atualiza(); }
    @Override public void onClick() { super.onClick(); Perfil.poeWifi(this, !Perfil.wifi(this)); atualiza(); }
    private void atualiza() {
        Tile t = getQsTile(); if (t == null) return;
        boolean s = Perfil.wifi(this); t.setState(s ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE); t.setSubtitle(getString(s ? R.string.wifi_fica : R.string.wifi_sai));
        t.updateTile();
    }
}

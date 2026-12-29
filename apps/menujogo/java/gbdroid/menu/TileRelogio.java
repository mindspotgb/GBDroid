package gbdroid.menu;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Ajuste rapido: o que a tela faz ao fechar a tampa. As mesmas tres opcoes da pagina, no mesmo lugar: um nunca desfaz o outro. */
public class TileRelogio extends TileService {
    @Override public void onStartListening() { super.onStartListening(); atualiza(); }
    @Override public void onClick() { super.onClick(); Perfil.poeTampa(this, (Perfil.tampa(this) + 1) % 3); atualiza(); }
    private void atualiza() {
        Tile t = getQsTile(); if (t == null) return;
        int n = Perfil.tampa(this); t.setState(n == 1 ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE); t.setSubtitle(getString(n == 0 ? R.string.tampa_b0 : n == 1 ? R.string.tampa_b1 : R.string.tampa_b2));
        t.updateTile();
    }
}

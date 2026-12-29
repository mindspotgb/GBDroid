package gbdroid.menu;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/** Recados do menu.sh: avaliar um app aberto pela primeira vez, ou o resultado da captura. */
public class Aviso extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (i.getBooleanExtra("abriu", false)) { Relogio.fecha(); return; }
        if (i.hasExtra("som")) { Som.toca(c, i.getStringExtra("som")); return; }
        if (i.getBooleanExtra("monitor", false)) { Monitor.liga(c); return; }
        if (i.hasExtra("filtro")) { Filtro.mostra(c, i.getIntExtra("filtro", 0), i.getIntExtra("tam", 3)); return; }
        String p = i.getStringExtra("avalia");
        if (p != null) { if (p.matches("[A-Za-z0-9._]+") && !p.startsWith(".")) Perfil.publica(c, p); return; }
        if (i.getBooleanExtra("ok", false)) Som.toca(c, "foto");
        Toast.makeText(c, i.getBooleanExtra("ok", false) ? R.string.foto_ok : R.string.foto_nao, Toast.LENGTH_SHORT).show();
    }
}

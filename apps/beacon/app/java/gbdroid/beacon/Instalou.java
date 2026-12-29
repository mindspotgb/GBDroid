package gbdroid.beacon;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Resposta do instalador do Android. Nao exportado: so o PendingIntent da Loja chega aqui. */
public class Instalou extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { Loja l = Loja.viva.get(); if (l != null) l.resposta(i); }
}

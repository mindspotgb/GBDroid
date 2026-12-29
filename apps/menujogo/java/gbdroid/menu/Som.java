package gbdroid.menu;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;

/** Sons do sistema (som.py, giro.py e avisos.py). Outros apps do GBDroid pedem por aqui (permissao so da mesma assinatura); o menu.sh, pelo Aviso.
 *  Seguem o volume de midia (no zero, nao tocam) e a chave "Sons do sistema" (Perfil.sons). */
public class Som extends BroadcastReceiver {
    private static MediaPlayer tocando;   // sem referencia, o coletor de lixo poderia cortar o som
    @Override public void onReceive(Context c, Intent i) { toca(c, i.getStringExtra("som")); }

    /** Volta na hora: segurar o aviso ate o fim do som atrasaria o seguinte. O ultimo pedido vale. */
    static void toca(Context c, String n) {
        int id = n == null || !Perfil.sons(c) ? 0 : n.equals("partida") ? R.raw.partida : n.equals("abre") ? R.raw.abre : n.equals("fecha") ? R.raw.fecha
                : n.equals("bateria") ? R.raw.bateria : n.equals("foto") ? R.raw.foto : n.equals("pronto") ? R.raw.pronto : 0;
        if (id == 0) return;
        if (tocando != null) { tocando.release(); tocando = null; }
        MediaPlayer m = MediaPlayer.create(c.getApplicationContext(), id, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(), AudioManager.AUDIO_SESSION_ID_GENERATE);
        if (m == null) return;
        tocando = m; m.start();
        new Handler(Looper.getMainLooper()).postDelayed(() -> { if (tocando == m) { m.release(); tocando = null; } }, 2500);
    }
}

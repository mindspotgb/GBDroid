package gbdroid.menu;

import android.os.SystemClock;
import android.os.UpdateEngine;
import android.os.UpdateEngineCallback;
import java.io.File;

/** Rodado pelo ota.sh com app_process, como root: conduz o update_engine do Android. "limpa" termina a atualizacao anterior; "instala" baixa e grava
 *  no outro lado. Sai com 0 se deu certo, 3 se a pessoa cancelou. Com um jogo aberto, espera: nada de disco e rede disputando com ele. */
public final class Ota {
    private static final int BAIXA = 3, CONFERE = 4, FINALIZA = 5, PRONTO = 6, CANCELADO = 48;
    private static final File JOGO = new File("/dev/gbdroid/emjogo"), PARA = new File("/dev/gbdroid/ota-para");
    private static volatile int estado = -1, fim = -1; private static volatile float pct; private static String dito = "";

    private static void poe(String k, String v) throws Exception { Class.forName("android.os.SystemProperties").getMethod("set", String.class, String.class).invoke(null, k, v); }
    private static void diz(String e, int p, String v) throws Exception { String t = e + " " + p + " " + v; if (!t.equals(dito)) { dito = t; poe("debug.gbdroid.ota", t); } }
    private static UpdateEngine liga() throws Exception {
        for (int i = 0; ; i++) try { return new UpdateEngine(); } catch (IllegalStateException x) { if (i == 40) throw x; Thread.sleep(500); }   // o servico acabou de ser chamado
    }
    private static int instala(UpdateEngine e, String[] a) throws Exception {
        String v = a[1];
        if (estado == PRONTO) return 0;
        try { e.applyPayload(a[2], 0, Long.parseLong(a[3]), new String[]{"FILE_HASH=" + a[6], "FILE_SIZE=" + a[3], "METADATA_HASH=" + a[4], "METADATA_SIZE=" + a[5]}); }
        catch (RuntimeException x) { if (estado < BAIXA || estado > FINALIZA) throw x; }   // ja estava em andamento: so acompanha
        boolean parado = false; long mexeu = SystemClock.elapsedRealtime(); float ultimo = -1;
        while (fim < 0) {
            Thread.sleep(500);
            if (PARA.exists()) { PARA.delete(); e.cancel(); Thread.sleep(1500); return 3; }
            boolean jogo = JOGO.exists();
            if (jogo != parado) try { if (jogo) e.suspend(); else e.resume(); parado = jogo; } catch (RuntimeException x) { }   // entre uma etapa e outra ele recusa: tenta de novo
            if (parado || pct != ultimo) { ultimo = pct; mexeu = SystemClock.elapsedRealtime(); }
            if (estado == BAIXA && SystemClock.elapsedRealtime() - mexeu > 600000) { e.cancel(); poe("debug.gbdroid.otaerro", "rede"); return 1; }
            diz(parado ? "espera" : estado == CONFERE || estado == FINALIZA ? "confere" : "baixa", Math.min(99, (int) (pct * 100)), v);
        }
        if (fim == 0) return 0;
        poe("debug.gbdroid.otaerro", fim == CANCELADO ? "-" : fim == 9 ? "rede" : fim == 60 ? "espaco" : String.valueOf(fim)); return fim == CANCELADO ? 3 : 1;
    }
    public static void main(String[] a) {
        int r = 1;
        try {
            UpdateEngine e = liga();
            e.bind(new UpdateEngineCallback() {
                @Override public void onStatusUpdate(int s, float p) { estado = s; pct = p; }
                @Override public void onPayloadApplicationComplete(int c) { fim = c; }
            });
            for (int i = 0; estado < 0 && i < 40; i++) Thread.sleep(100);
            r = a[0].equals("instala") ? instala(e, a) : estado == PRONTO || e.cleanupAppliedPayload() == 0 ? 0 : 1;
        } catch (Throwable x) { android.util.Log.w("GBDOta", x); try { poe("debug.gbdroid.otaerro", "motor"); } catch (Exception y) { } }
        System.exit(r);
    }
}

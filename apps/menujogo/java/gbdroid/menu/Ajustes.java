package gbdroid.menu;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;

/** GBDroid Settings: o unico menu do console nas Configuracoes do Android; tambem abre ao segurar os botoes da barra rapida. */
public class Ajustes extends Painel {
    private static final String[] CASAS = {"gbdroid.inicio", "com.android.launcher3"};
    private Escolha casa, tampa; private Chave wifi, sons;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); topo(getString(R.string.ajustes_aparelho), "GBDroid " + Atualiza.instalada());
        casa = escolha(R.drawable.p_casa, AZUL, getString(R.string.casa), new String[]{getString(R.string.casa_console), getString(R.string.casa_android)}, n -> { Perfil.pede(this, "casa " + CASAS[n]); casa.det.setText(R.string.casa_det); });
        tampa = escolha(R.drawable.p_tampa, ROXO, getString(R.string.ao_fechar), new String[]{getString(R.string.tampa_b0), getString(R.string.tampa_b1), getString(R.string.tampa_b2)}, n -> { Perfil.poeTampa(this, n); explica(n); });
        wifi = new Chave(); item(R.drawable.p_wifi, VERDE, getString(R.string.wifi_repouso), getString(R.string.wifi_det), wifi, () -> { boolean s = !wifi.ligada; wifi.poe(s); Perfil.poeWifi(this, s); diz(); });
        sons = new Chave(); item(R.drawable.p_som, ROXO, getString(R.string.sons), getString(R.string.sons_det), sons, () -> { boolean s = !sons.ligada; sons.poe(s); Perfil.poeSons(this, s); dizSons(); if (s) Som.toca(this, "pronto"); });
        item(R.drawable.p_botoes, AMBAR, getString(R.string.teste_botoes), getString(R.string.teste_det), seta(), () -> startActivity(new Intent(this, Teste.class)));
        item(R.drawable.p_atualiza, AZUL, getString(R.string.at_titulo), getString(R.string.at_det), seta(), () -> startActivity(new Intent(this, Atualiza.class)));
        secao(R.string.restaurar);
        item(R.drawable.p_assistente, VERDE, getString(R.string.refazer), getString(R.string.refazer_det), seta(), () -> { Perfil.pede(this, "assistente"); finish(); });   // reabre o assistente sem apagar nada
        item(R.drawable.p_rede, CINZA, getString(R.string.rede), getString(R.string.rede_det), seta(), () -> Perfil.pede(this, "rede"));
        item(R.drawable.p_refaz, AMBAR, getString(R.string.padrao), getString(R.string.padrao_det), null, () -> confirma(R.string.padrao, R.string.padrao_aviso, R.string.padrao_sim, () -> Perfil.pede(this, "padrao sim")));
        item(R.drawable.p_apaga, VERMELHO, getString(R.string.fabrica), getString(R.string.fabrica_det), seta(), () -> Perfil.pede(this, "fabrica"));   // a confirmacao e do proprio Android
    }
    private void explica(int n) { tampa.det.setText(n == 0 ? getString(R.string.f_relogio) + ". " + getString(R.string.f_carga) : n == 1 ? getString(R.string.f_apaga_det) : getString(R.string.f_tempo)); }
    /** O leitor de tela precisa ouvir o estado da chave, que e so desenho. */
    private void diz() { ((android.view.View) wifi.getParent()).setStateDescription(getString(wifi.ligada ? R.string.wifi_fica : R.string.wifi_sai)); }

    private void dizSons() { ((android.view.View) sons.getParent()).setStateDescription(getString(sons.ligada ? R.string.sons_sim : R.string.sons_nao)); }

    /** Pode ter mudado pela barra rapida ou pelo Android. */
    @Override protected void onResume() {
        super.onResume();
        ResolveInfo r = getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        int k = r == null ? -1 : java.util.Arrays.asList(CASAS).indexOf(r.activityInfo.packageName); casa.poe(k);
        casa.det.setText(k < 0 && r != null ? r.loadLabel(getPackageManager()) : getString(R.string.casa_det));   // outra tela inicial instalada pelo usuario: mostra o nome dela
        int n = Perfil.tampa(this); tampa.poe(n); explica(n); wifi.poe(Perfil.wifi(this)); diz(); sons.poe(Perfil.sons(this)); dizSons();
    }
}

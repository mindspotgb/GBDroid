package gbdroid.wizard;

import android.net.wifi.WifiConfiguration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Uma rede da lista do Android ("cmd wifi list-scan-results", ver redes.sh). */
final class Rede {
    static final int ABERTA = 0, SENHA = 1, SENHA3 = 2, OWE = 3, OUTRA = 4;   // OUTRA (WEP, empresa): so na tela do Android
    final String nome; final int sinal, tipo;
    Rede(String n, int s, int t) { nome = n; sinal = s; tipo = t; }
    int barras() { return sinal >= -60 ? 3 : sinal >= -72 ? 2 : 1; }

    /** BSSID, frequencia, sinal (com ou sem o de cada antena), idade, nome (pode ter espaco e colchete) e recursos. */
    private static final Pattern LINHA = Pattern.compile("^\\s*[0-9a-fA-F:]{17}\\s+\\d+\\s+(-?\\d+)\\S*\\s+\\S+\\s+(.*?)\\s*((?:\\[(?:WPA|RSN|WEP|ESS|IBSS|WPS|OWE|MFP|P2P|SAE|EAP|WAPI|FILS|PASSPOINT|DPP)[^\\]]*\\])+)\\s*$");
    /** Uma por nome, a mais forte primeiro; as ocultas (sem nome) ficam de fora. */
    static List<Rede> le(String t) {
        Map<String, Rede> m = new LinkedHashMap<>();
        if (t != null) for (String l : t.split("\n")) {
            Matcher x = LINHA.matcher(l); if (!x.matches() || x.group(2).isEmpty()) continue;
            Rede r = new Rede(x.group(2), Integer.parseInt(x.group(1)), tipo(x.group(3))), a = m.get(r.nome);
            if (a == null || r.sinal > a.sinal) m.put(r.nome, r);
        }
        List<Rede> l = new ArrayList<>(m.values()); l.sort((a, b) -> b.sinal - a.sinal); return l;
    }
    private static int tipo(String f) {
        return f.contains("EAP") || f.contains("WEP") || f.contains("WAPI") ? OUTRA : f.contains("PSK") ? SENHA : f.contains("SAE") ? SENHA3 : f.contains("OWE") ? OWE : ABERTA;
    }
    @SuppressWarnings("deprecation")
    WifiConfiguration config(String senha) {
        WifiConfiguration c = new WifiConfiguration(); c.SSID = '"' + nome + '"';
        c.setSecurityParams(tipo == SENHA ? WifiConfiguration.SECURITY_TYPE_PSK : tipo == SENHA3 ? WifiConfiguration.SECURITY_TYPE_SAE : tipo == OWE ? WifiConfiguration.SECURITY_TYPE_OWE : WifiConfiguration.SECURITY_TYPE_OPEN);
        if (senha != null) c.preSharedKey = '"' + senha + '"';
        return c;
    }
}

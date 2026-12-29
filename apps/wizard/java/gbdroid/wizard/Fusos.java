package gbdroid.wizard;

import android.icu.text.TimeZoneNames;
import android.icu.util.TimeZone;
import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Fusos horarios do proprio Android, por pais e ja no idioma da pessoa. Lugares com a mesma hora o ano todo viram uma linha so. */
final class Fusos {
    static final class Fuso { final String id, nome, hora; final int desvio; final List<String> todos; Fuso(String i, String n, String h, int d, List<String> g) { id = i; nome = n; hora = h; desvio = d; todos = g; }
        boolean vale(String z) { return todos.contains(z) || todos.contains(TimeZone.getCanonicalID(z)); } }
    static final class Pais { final String codigo, nome; Pais(String c, String n) { codigo = c; nome = n; } }

    private final Map<String, List<String>> ids = new HashMap<>();
    final List<Pais> paises = new ArrayList<>();
    private final Locale l;

    Fusos(Locale idioma) {
        l = idioma;
        for (String id : TimeZone.getAvailableIDs(TimeZone.SystemTimeZoneType.CANONICAL_LOCATION, null, null)) {
            String p; try { p = TimeZone.getRegion(id); } catch (IllegalArgumentException x) { continue; }
            if (p.length() == 2) ids.computeIfAbsent(p, k -> new ArrayList<>()).add(id);
        }
        for (String p : ids.keySet()) paises.add(new Pais(p, new Locale("", p).getDisplayCountry(l)));
        Collator c = Collator.getInstance(l); paises.sort((a, b) -> c.compare(a.nome, b.nome));
    }
    boolean tem(String pais) { return ids.containsKey(pais); }

    /** Pais do fuso em uso; nulo se ele nao for de um lugar (UTC). */
    String pais(String id) { try { String p = TimeZone.getRegion(id); return tem(p) ? p : null; } catch (IllegalArgumentException x) { return null; } }

    /** Do oeste para o leste. */
    List<Fuso> de(String pais) {
        long t = System.currentTimeMillis(); TimeZoneNames n = TimeZoneNames.getInstance(l);
        Map<String, List<String>> grupos = new LinkedHashMap<>();
        for (String id : ids.getOrDefault(pais, new ArrayList<>())) {
            TimeZone z = TimeZone.getTimeZone(id); StringBuilder k = new StringBuilder(String.valueOf(n.getMetaZoneID(id, t)));
            for (int m = 0; m < 12; m++) k.append(' ').append(z.getOffset(t + m * 30L * 86_400_000));   // separa quem tem horario de verao de quem nao tem
            grupos.computeIfAbsent(k.toString(), x -> new ArrayList<>()).add(id);
        }
        List<Fuso> r = new ArrayList<>(); Map<String, Integer> vezes = new HashMap<>();
        for (List<String> g : grupos.values()) vezes.merge(nome(g.get(0)), 1, Integer::sum);
        for (List<String> g : grupos.values()) {
            String id = g.get(0), meta = n.getMetaZoneID(id, t), ref = meta == null ? null : n.getReferenceZoneID(meta, pais);
            if (ref != null && g.contains(ref)) id = ref;   // a cidade mais conhecida do grupo
            String nome = nome(id), cidade = n.getExemplarLocationName(id);
            if (cidade != null && vezes.getOrDefault(nome(g.get(0)), 1) > 1) nome = cidade;   // dois com o mesmo nome: vale a cidade
            int d = TimeZone.getTimeZone(id).getOffset(t); r.add(new Fuso(id, nome, gmt(d), d, g));
        }
        r.sort((a, b) -> a.desvio - b.desvio); return r;
    }
    private String nome(String id) { return TimeZone.getTimeZone(id).getDisplayName(false, TimeZone.LONG_GENERIC, l); }
    static String gmt(int d) { int m = Math.abs(d) / 60_000; return "GMT" + (d < 0 ? "−" : "+") + m / 60 + (m % 60 == 0 ? "" : String.format(Locale.ROOT, ":%02d", m % 60)); }
}

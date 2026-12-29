// Leitor do firmware .pac da Unisoc/Anbernic. O instalador consome o .pac oficial (baixado pelo
// usuario) como fonte unica dos binarios da fabrica: dele saem o FDL1/FDL2 (para operar o modo FDL)
// e as particoes stock (para desbloquear e para voltar ao original). Nada disso e redistribuido.
// Cabecalho: contagem em 0x434, inicio da tabela em 0x438, cada entrada tem 2580 bytes; os dados vem
// em seguida, na ordem da tabela (offset acumulado). Validado contra o .pac V1.44 (69/71; as 2
// restantes sao comandos "erase" sem dados).
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Security.Cryptography;

static class Pac {
    const int TABELA = 0x84C, PASSO = 2580, HICAB = 0x434;
    public class Item { public string Id; public long Bytes, Offset; }

    static uint U32(byte[] d, int o) { return (uint)(d[o] | d[o+1]<<8 | d[o+2]<<16 | d[o+3]<<24); }

    /// Lista as entradas do .pac (id, tamanho, posicao no arquivo), na ordem da tabela.
    public static List<Item> Ler(string caminho) {
        using (FileStream f = new FileStream(caminho, FileMode.Open, FileAccess.Read, FileShare.Read)) {
            long fim = f.Length; byte[] cab = Cabecalho(f, fim);
            List<Item> itens = Tabela(cab); long pos = itens.Count > 0 ? itens[itens.Count - 1].Offset + itens[itens.Count - 1].Bytes : 0;
            if (pos != fim) throw new Falha(Textos.T("x_pac"));   // o fim dos dados tem de fechar com o arquivo
            return itens;
        }
    }

    static byte[] Cabecalho(FileStream f, long tam) {
        byte[] c = new byte[8]; f.Seek(HICAB, SeekOrigin.Begin); if (f.Read(c, 0, 8) != 8) throw new Falha(Textos.T("x_pac"));
        int n = (int)U32(c, 0); long lista = U32(c, 4);
        if (n <= 0 || n > 4096 || lista < TABELA || lista + (long)n * PASSO > tam) throw new Falha(Textos.T("x_pac"));
        byte[] t = new byte[lista + (long)n * PASSO]; f.Seek(0, SeekOrigin.Begin); int lido = 0; while (lido < t.Length) { int k = f.Read(t, lido, t.Length - lido); if (k <= 0) throw new Falha(Textos.T("x_pac")); lido += k; }
        return t;
    }

    /// Le a tabela a partir do cabecalho em memoria (bastam os primeiros bytes do .pac): nao valida o fim.
    public static List<Item> Tabela(byte[] cab) {
        if (cab.Length < HICAB + 8) throw new Falha(Textos.T("x_pac"));
        int n = (int)U32(cab, HICAB); long lista = U32(cab, HICAB + 4);
        if (n <= 0 || n > 4096 || lista < TABELA || lista + (long)n * PASSO > cab.Length) throw new Falha(Textos.T("x_pac"));
        List<Item> itens = new List<Item>(); long pos = lista + (long)n * PASSO;
        for (int i = 0; i < n; i++) {
            int b = (int)lista + i * PASSO;
            string id = System.Text.Encoding.Unicode.GetString(cab, b + 4, 256); int z = id.IndexOf('\0'); if (z >= 0) id = id.Substring(0, z);
            long tam = U32(cab, b + 0x604) | ((long)U32(cab, b + 0x5fc) << 32);
            itens.Add(new Item { Id = id, Bytes = tam, Offset = pos }); pos += tam;
        }
        return itens;
    }

    public static Item Acha(List<Item> itens, string id) { return itens.FirstOrDefault(x => string.Equals(x.Id, id, StringComparison.OrdinalIgnoreCase) && x.Bytes > 0); }

    /// Le os bytes de uma entrada. so para itens pequenos (FDL, splloader, uboot, vbmeta); o super vai em blocos.
    public static byte[] Bytes(string caminho, Item it) {
        if (it.Bytes > 64 << 20) throw new Falha(Textos.T("x_pac"));
        byte[] d = new byte[it.Bytes];
        using (FileStream f = new FileStream(caminho, FileMode.Open, FileAccess.Read, FileShare.Read)) {
            f.Seek(it.Offset, SeekOrigin.Begin); int lido = 0; while (lido < d.Length) { int k = f.Read(d, lido, d.Length - lido); if (k <= 0) throw new Falha(Textos.T("x_pac")); lido += k; }
        }
        return d;
    }

    /// Percorre os blocos de uma entrada (para gravar o super sem carregar tudo na memoria).
    public static IEnumerable<ArraySegment<byte>> Blocos(FileStream f, Item it, int passo = 1 << 20) {
        f.Seek(it.Offset, SeekOrigin.Begin); long resta = it.Bytes; byte[] buf = new byte[passo];
        while (resta > 0) { int alvo = (int)Math.Min(passo, resta); int lido = 0; while (lido < alvo) { int k = f.Read(buf, lido, alvo - lido); if (k <= 0) throw new Falha(Textos.T("x_pac")); lido += k; } resta -= alvo; yield return new ArraySegment<byte>(buf, 0, alvo); }
    }
}

// Desbloqueio do bootloader do Rotate (T618/UMS512). Tudo roda no PC, sobre o SPL e o U-Boot
// lidos do proprio aparelho por FDL; nenhum binario de terceiros e distribuido.
//
// Por que funciona (comprovado no aparelho em 20/12): a BootROM so confere o hash DHTB do SPL,
// nao a assinatura RSA. Entao: anula as 4 verificacoes RSA do SPL e recalcula o hash; e aplica no
// U-Boot 7 patches que o deixam "desbloqueado" e pulam a AVB. Patches derivados do UnisocBypass
// (MIT, TheGammaSqueeze); a mascara deixa cada patch casar com variacoes de build da V1.44.
using System;
using System.Linq;
using System.Security.Cryptography;

static class Desbloqueio {
    // cbz w0,.+8 ; mov w0,#5  -- o par invariante no meio de cada bloco de verificacao RSA do SPL
    static readonly byte[] VERIFY_FAIL = { 0x60, 0x00, 0x00, 0x34, 0xA0, 0x00, 0x80, 0x52 };
    static readonly byte[] NOP = { 0x1F, 0x20, 0x03, 0xD5 };   // D503201F

    // (code_off, orig, new, mascara) -- os 7 patches do U-Boot
    static readonly uint[][] UBOOT = {
        new uint[]{0x78c98, 0x34000060, 0x14000003, 0xFFFFFFFF},  // forca o parser do estado para "destravado"
        new uint[]{0x20330, 0x90001080, 0x52800000, 0x9F00001F},  // SKIP_VERIFY: adrp -> mov w0,#0
        new uint[]{0x20334, 0xA9BE7BFD, 0xD65F03C0, 0xFF80FFFF},  // SKIP_VERIFY: stp -> ret
        new uint[]{0x20288, 0xD00003A0, 0xD503201F, 0x9F00001F},  // tira o aviso INFO_UNLOCK (1/3)
        new uint[]{0x2028c, 0x9118E400, 0xD503201F, 0xFFC003FF},  // (2/3)
        new uint[]{0x20290, 0x97FFBBA4, 0xD503201F, 0xFC000000},  // (3/3)
        new uint[]{0x20fec, 0xB9400001, 0x52800041, 0xFFFFFFFF},  // verifiedbootstate sempre "orange"
    };

    static uint U32(byte[] d, int o) { return (uint)(d[o] | d[o+1]<<8 | d[o+2]<<16 | d[o+3]<<24); }
    static void P32(byte[] d, int o, uint v) { d[o]=(byte)v; d[o+1]=(byte)(v>>8); d[o+2]=(byte)(v>>16); d[o+3]=(byte)(v>>24); }
    static long U64(byte[] d, int o) { long v=0; for (int i=7; i>=0; i--) v=(v<<8)|d[o+i]; return v; }

    static int Acha(byte[] d, byte[] alvo, int ini, int fim) {
        for (int i = ini; i <= fim - alvo.Length; i++) { int k=0; while (k<alvo.Length && d[i+k]==alvo[k]) k++; if (k==alvo.Length) return i; }
        return -1;
    }

    static void Dhtb(byte[] d) {   // recalcula o hash DHTB (e o do SIMGHDR por offset fixo) do payload
        if (d.Length < 0x38 || d[0]!='D'||d[1]!='H'||d[2]!='T'||d[3]!='B') throw new Falha(Textos.T("x_uboot"));
        long tam = U64(d, 0x30); int ini = 0x200; if (ini + tam > d.Length) throw new Falha(Textos.T("x_uboot"));
        byte[] h; using (SHA256 s = new SHA256Cng()) h = s.ComputeHash(d, ini, (int)tam);
        Array.Copy(h, 0, d, 0x08, 32);
        int sim = ini + (int)tam;
        if (sim + 0x18C <= d.Length && d[sim]=='S'&&d[sim+1]=='I'&&d[sim+2]=='M'&&d[sim+3]=='G'&&d[sim+4]=='H'&&d[sim+5]=='D'&&d[sim+6]=='R'&&d[sim+7]==0)
            Array.Copy(h, 0, d, sim + 0x16C, 32);
    }

    /// U-Boot destravado a partir do stock. Devolve a imagem pronta para gravar em uboot_b.
    /// parcial: aceita trechos que uma gravacao cortada ja tinha trocado (quem chama confere o SHA-256 do resultado).
    public static byte[] Uboot(byte[] stock, bool parcial = false) {
        byte[] d = (byte[])stock.Clone();
        if (d.Length < 4 || d[0]!='D'||d[1]!='H'||d[2]!='T'||d[3]!='B') throw new Falha(Textos.T("x_uboot"));
        long tam = U64(d, 0x30);
        foreach (uint[] p in UBOOT) {
            int off = 0x200 + (int)p[0]; if (off + 4 > 0x200 + tam) throw new Falha(Textos.T("x_uboot"));
            if ((U32(d, off) & p[3]) != (p[1] & p[3]) && !(parcial && U32(d, off) == p[2])) throw new Falha(Textos.T("x_uboot"));   // build diferente
            P32(d, off, p[2]);
        }
        Dhtb(d); return d;
    }

    /// SPL com as 4 verificacoes RSA anuladas, a partir do stock (splloader). Para gravar em splloader e splloader_bak.
    public static byte[] Spl(byte[] stock) {
        byte[] d = (byte[])stock.Clone();
        if (d.Length < 0x34 || d[0]!='D'||d[1]!='H'||d[2]!='T'||d[3]!='B') throw new Falha(Textos.T("x_spl"));
        int lo = 0x200, hi = 0x200 + (int)U32(d, 0x30); if (hi > d.Length) throw new Falha(Textos.T("x_spl"));
        int achados = 0;
        for (int i = Acha(d, VERIFY_FAIL, lo, hi); i >= 0; i = Acha(d, VERIFY_FAIL, i + 1, hi)) {
            int bloco = i - 4; for (int k = 0; k < 4; k++) Array.Copy(NOP, 0, d, bloco + k*4, 4); achados++;
        }
        if (achados != 4) throw new Falha(Textos.T("x_spl"));
        byte[] h; using (SHA256 s = new SHA256Cng()) h = s.ComputeHash(d, lo, hi - lo);
        Array.Copy(h, 0, d, 0x08, 32);                                  // hash DHTB
        byte[] marca = { 0x00, 0x01, 0x00, 0x01 };                      // expoente RSA: marca o fim da chave publica
        int j = Acha(d, marca, hi, Math.Min(d.Length, hi + 0x400)); if (j < 0) throw new Falha(Textos.T("x_spl"));
        Array.Copy(h, 0, d, j + 4 + 256, 32);                           // hash guardado no SIMGHDR
        return d;
    }

    public static string Sha(byte[] d) { using (SHA256 s = new SHA256Cng()) return BitConverter.ToString(s.ComputeHash(d)).Replace("-", "").ToLowerInvariant(); }
}

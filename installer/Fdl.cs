// Protocolo FDL/BROM da Unisoc, portado fielmente do flash_unlock.py/emergencia.py (comprovados no
// aparelho). Fala por um "cano" (WinUSB real, ou um mock nos testes). A sequencia: handshake na BROM,
// carrega o FDL1 na RAM (0x5500) e executa, handshake no FDL1, carrega o FDL2 (0x9EFFFE00); dai le e
// grava particoes. Quadros no estilo HDLC (~ ... ~) com escape; checksum CRC16 na BROM, soma no FDL.
using System;
using System.Collections.Generic;
using System.IO;

interface ICano { void Escreve(byte[] b); int Le(byte[] buf, int off, int n, int ms); }

class Fdl {
    readonly ICano cano; bool rom = true;
    public Fdl(ICano c) { cano = c; }

    // ---- checksum ----
    static byte[] Crc16(byte[] b, int n) {   // CRC16-CCITT/XMODEM, big-endian (BROM)
        ushort crc = 0;
        for (int i = 0; i < n; i++) { crc ^= (ushort)(b[i] << 8); for (int k = 0; k < 8; k++) crc = (crc & 0x8000) != 0 ? (ushort)((crc << 1) ^ 0x1021) : (ushort)(crc << 1); }
        return new[] { (byte)(crc >> 8), (byte)crc };
    }
    static byte[] Soma(byte[] b, int n, bool rx) {   // soma de palavras de 16 bits (FDL)
        long s = 0; int i = 0; for (; i + 1 < n; i += 2) s += (uint)(b[i] | b[i+1] << 8); if (i < n) s += b[i];
        while ((s >> 16) != 0) s = (s & 0xffff) + (s >> 16); s ^= 0xffff;
        return rx || n % 2 == 0 ? new[] { (byte)s, (byte)(s >> 8) } : new[] { (byte)(s >> 8), (byte)s };
    }
    byte[] Soma(byte[] b, int n) { return rom ? Crc16(b, n) : Soma(b, n, false); }

    // ---- quadro ----
    byte[] Quadro(int c, byte[] b) {
        byte[] corpo = new byte[4 + b.Length];
        corpo[0] = (byte)(c >> 8); corpo[1] = (byte)c; corpo[2] = (byte)(b.Length >> 8); corpo[3] = (byte)b.Length; Array.Copy(b, 0, corpo, 4, b.Length);
        byte[] cs = Soma(corpo, corpo.Length); byte[] junto = new byte[corpo.Length + cs.Length]; Array.Copy(corpo, junto, corpo.Length); Array.Copy(cs, 0, junto, corpo.Length, cs.Length);
        List<byte> o = new List<byte> { (byte)'~' };
        foreach (byte x in junto) { if (x == (byte)'}') { o.Add((byte)'}'); o.Add((byte)']'); } else if (x == (byte)'~') { o.Add((byte)'}'); o.Add((byte)'^'); } else o.Add(x); }
        o.Add((byte)'~'); return o.ToArray();
    }

    readonly List<byte> acum = new List<byte>();
    bool PegaQuadro(out int code, out byte[] data) {
        code = 0; data = null;
        int ini = acum.IndexOf((byte)'~'); if (ini < 0) { if (acum.Count > 140000) acum.Clear(); return false; }
        int fim = acum.IndexOf((byte)'~', ini + 1); if (fim < 0) return false;
        List<byte> raw = new List<byte>();
        for (int i = ini + 1; i < fim; i++) { byte x = acum[i]; if (x == (byte)'}' && i + 1 < fim) { byte y = acum[++i]; raw.Add(y == (byte)'^' ? (byte)'~' : y == (byte)']' ? (byte)'}' : y); } else raw.Add(x); }
        acum.RemoveRange(0, fim + 1);
        if (raw.Count < 6) return false;
        byte[] r = raw.ToArray(); int n = r[2] << 8 | r[3];
        if (r.Length != n + 6) return false;
        code = r[0] << 8 | r[1]; data = new byte[n]; Array.Copy(r, 4, data, 0, n); return true;
    }

    int ultCod;
    byte[] Recebe(int ms) {
        byte[] buf = new byte[65536]; DateTime fim = DateTime.UtcNow.AddMilliseconds(ms);
        while (DateTime.UtcNow < fim) {
            int code; byte[] data; if (PegaQuadro(out code, out data)) { ultCod = code; return data; }
            int k = cano.Le(buf, 0, buf.Length, 200); for (int i = 0; i < k; i++) acum.Add(buf[i]);
        }
        throw new Falha(Textos.T("x_sumiu"));
    }

    byte[] Cmd(int c, byte[] b, int[] ok, int ms) {
        cano.Escreve(Quadro(c, b ?? new byte[0])); byte[] d = Recebe(ms);
        bool achou = false; foreach (int o in ok) if (ultCod == o) achou = true; if (!achou) throw new Falha(Textos.T("x_sumiu"));
        return d;
    }

    static byte[] Nome(string n) { byte[] u = System.Text.Encoding.Unicode.GetBytes(n); byte[] c = new byte[72]; Array.Copy(u, c, Math.Min(u.Length, 72)); return c; }
    static byte[] Le32(uint v) { return new[] { (byte)v, (byte)(v >> 8), (byte)(v >> 16), (byte)(v >> 24) }; }
    static byte[] Be(uint a, uint b) { return new[] { (byte)(a>>24),(byte)(a>>16),(byte)(a>>8),(byte)a, (byte)(b>>24),(byte)(b>>16),(byte)(b>>8),(byte)b }; }

    public void Ola() {   // handshake: manda ~ ate vir a versao, confirma com cmd(0)
        for (int t = 0; t < 20; t++) {
            cano.Escreve(rom ? new byte[] { (byte)'~' } : new byte[] { (byte)'~', (byte)'~', (byte)'~', (byte)'~' });
            try { byte[] d = Recebe(350); if (ultCod == 0x81) { Cmd(0, new byte[0], new[] { 0x80 }, 2000); return; } if (ultCod == 0x80) continue; } catch (Falha) { }
        }
        throw new Falha(Textos.T("x_sumiu"));
    }
    public void Carrega(uint addr, byte[] data) {   // poe um loader na RAM e executa
        Cmd(1, Be(addr, (uint)data.Length), new[] { 0x80 }, 15000);
        for (int j = 0; j < data.Length; j += 512) { int n = Math.Min(512, data.Length - j); byte[] p = new byte[n]; Array.Copy(data, j, p, 0, n); Cmd(2, p, new[] { 0x80 }, 15000); }
        Cmd(3, new byte[0], new[] { 0x80 }, 15000); Cmd(4, new byte[0], rom ? new[] { 0x80 } : new[] { 0x80, 0x96 }, 15000);
    }
    public void Grava(string nome, byte[] data) {
        Cmd(0x01, Concat(Nome(nome), Le32((uint)data.Length)), new[] { 0x80 }, 15000);
        for (int off = 0; off < data.Length; off += 4096) { int n = Math.Min(4096, data.Length - off); byte[] p = new byte[n]; Array.Copy(data, off, p, 0, n); Cmd(0x02, p, new[] { 0x80 }, 15000); }
        Cmd(0x03, new byte[0], new[] { 0x80 }, 15000);
    }
    public void GravaFluxo(string nome, long tam, IEnumerable<ArraySegment<byte>> blocos, Action<long> anda) {
        // acima de 4 GB (super do stock) o tamanho vai em 64 bits, como na emergencia.py ja provada no aparelho
        byte[] cab = tam >> 32 != 0 ? Concat(Concat(Le32((uint)tam), Le32((uint)(tam >> 32))), new byte[8]) : Le32((uint)tam);
        Cmd(0x01, Concat(Nome(nome), cab), new[] { 0x80 }, 15000); long feito = 0;
        foreach (ArraySegment<byte> seg in blocos) {
            for (int off = 0; off < seg.Count; off += 4096) { int n = Math.Min(4096, seg.Count - off); byte[] p = new byte[n]; Array.Copy(seg.Array, seg.Offset + off, p, 0, n); Cmd(0x02, p, new[] { 0x80 }, 15000); }
            feito += seg.Count; if (anda != null) anda(feito);
        }
        if (feito != tam) throw new Falha(Textos.T("x_pac")); Cmd(0x03, new byte[0], new[] { 0x80 }, 15000);
    }
    public byte[] Le(string nome, int n) {
        Cmd(0x10, Concat(Nome(nome), Le32((uint)n)), new[] { 0x80 }, 10000);
        byte[] buf = new byte[n]; int got = 0;
        while (got < n) { int size = Math.Min(4096, n - got); byte[] d = Cmd(0x11, Concat(Le32((uint)size), Le32((uint)got)), new[] { 0x93 }, 10000); if (d.Length != size) throw new Falha(Textos.T("x_sumiu")); Array.Copy(d, 0, buf, got, size); got += size; }
        Cmd(0x12, new byte[0], new[] { 0x80 }, 10000); return buf;
    }
    /// Reinicia o aparelho. Ele some da USB: sem resposta tambem vale.
    public void Reinicia() { try { Cmd(0x05, new byte[0], new[] { 0x80 }, 3000); } catch (Falha) { } catch (IOException) { } catch (InvalidOperationException) { } catch (TimeoutException) { } }
    public void Modo(bool brom) { rom = brom; acum.Clear(); }
    static byte[] Concat(byte[] a, byte[] b) { byte[] r = new byte[a.Length + b.Length]; Array.Copy(a, r, a.Length); Array.Copy(b, 0, r, a.Length, b.Length); return r; }
}

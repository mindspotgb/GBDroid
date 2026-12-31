// Modo de desbloqueio/resgate da Unisoc (1782:4D00) pela porta serial do navegador (Web Serial).
// Porte fiel do Fdl.cs do instalador: handshake na BootROM, carrega FDL1/FDL2, le e grava particoes.
// Quadros estilo HDLC (~ ... ~) com escape; checksum CRC16 na BROM, soma de 16 bits no FDL.

const crc16 = (b, n) => { let c = 0; for (let i = 0; i < n; i++) { c ^= b[i] << 8; for (let k = 0; k < 8; k++) c = c & 0x8000 ? (c << 1 ^ 0x1021) & 0xffff : c << 1 & 0xffff; } return [c >> 8, c & 255]; };
function soma(b, n, rx) { let s = 0, i = 0; for (; i + 1 < n; i += 2) s += b[i] | b[i + 1] << 8; if (i < n) s += b[i]; while (s >>> 16) s = (s & 0xffff) + (s >>> 16); s = (s ^ 0xffff) & 0xffff; return rx || n % 2 === 0 ? [s & 255, s >> 8] : [s >> 8, s & 255]; }

export class Fdl {
  static FILTRO = { usbVendorId: 0x1782, usbProductId: 0x4d00 };
  constructor(p) { this.p = p; this.ac = []; this.rom = true; this._esp = null; }
  _acorda() { if (this._esp) { const f = this._esp; this._esp = null; f(); } }
  static async escolhe(todas) { return new Fdl(await navigator.serial.requestPort(todas ? {} : { filters: [Fdl.FILTRO] })); }
  async abre() {
    await this.p.open({ baudRate: 115200, bufferSize: 1 << 20 }); this.w = this.p.writable.getWriter(); this.r = this.p.readable.getReader();
    this.lendo = (async () => { try { for (;;) { const { value, done } = await this.r.read(); if (done) { this._acorda(); return; } for (const x of value) this.ac.push(x); this._acorda(); } } catch (e) { this.falha = e; this._acorda(); } })();
  }
  async fecha() { try { await this.r.cancel(); await this.lendo; this.r.releaseLock(); this.w.releaseLock(); } finally { await this.p.close(); } }

  cksum(b, n) { return this.rom ? crc16(b, n) : soma(b, n, false); }
  async escreve(bytes) { const x = await this.w.write(Uint8Array.from(bytes)); return x; }
  quadroEnvio(cod, dados) {
    const corpo = [cod >> 8, cod & 255, dados.length >> 8, dados.length & 255, ...dados];
    const cs = this.cksum(corpo, corpo.length); const junto = [...corpo, ...cs];
    const o = [0x7e]; for (const x of junto) { if (x === 0x7d) o.push(0x7d, 0x5d); else if (x === 0x7e) o.push(0x7d, 0x5e); else o.push(x); } o.push(0x7e);
    return o;
  }
  pegaQuadro() {
    const i = this.ac.indexOf(0x7e); if (i < 0) { if (this.ac.length > 140000) this.ac.length = 0; return null; }
    const f = this.ac.indexOf(0x7e, i + 1); if (f < 0) return null;
    const raw = []; for (let k = i + 1; k < f; k++) { let x = this.ac[k]; if (x === 0x7d && k + 1 < f) x = this.ac[++k] ^ 0x20; raw.push(x); }
    this.ac.splice(0, f + 1);
    if (raw.length < 6) return null;
    const n = raw[2] << 8 | raw[3]; if (raw.length !== n + 6) return null;
    return { cod: raw[0] << 8 | raw[1], dados: raw.slice(4, 4 + n) };
  }
  async recebe(ms) {
    const fim = Date.now() + ms;
    for (;;) {
      if (this.falha) throw this.falha;
      const q = this.pegaQuadro();
      if (q) { this.ultCod = q.cod; return q.dados; }
      const resta = fim - Date.now();
      if (resta <= 0) throw new Error('the Rotate did not respond');
      await new Promise(r => {
        const ac = () => { clearTimeout(t); r(); };
        const t = setTimeout(() => { if (this._esp === ac) this._esp = null; r(); }, resta);
        this._esp = ac;
      });
    }
  }
  async cmd(cod, dados, ok, ms = 15000) {
    await this.escreve(this.quadroEnvio(cod, dados || [])); const d = await this.recebe(ms);
    if (!ok.includes(this.ultCod)) throw new Error('unexpected reply ' + this.ultCod.toString(16)); return d;
  }

  // ---- utilitarios de campo ----
  static nome(s) { const u = new TextEncoder('utf-16le'); const b = new Uint8Array(72); const e = []; for (const ch of s) { const c = ch.charCodeAt(0); e.push(c & 255, c >> 8); } b.set(e.slice(0, 72)); return [...b]; }
  static le32(v) { return [v & 255, v >> 8 & 255, v >> 16 & 255, v >>> 24 & 255]; }
  static be(a, b) { return [a >>> 24 & 255, a >> 16 & 255, a >> 8 & 255, a & 255, b >>> 24 & 255, b >> 16 & 255, b >> 8 & 255, b & 255]; }

  async ola() {
    for (let t = 0; t < 20; t++) {
      if (this.falha) throw this.falha;
      await this.escreve(this.rom ? [0x7e] : [0x7e, 0x7e, 0x7e, 0x7e]);
      try { await this.recebe(350); if (this.ultCod === 0x81) { await this.cmd(0, [], [0x80], 2000); return; } if (this.ultCod === 0x80) continue; } catch (e) {}
    }
    throw new Error('the Rotate did not respond');
  }
  modo(brom) { this.rom = brom; this.ac.length = 0; }
  async carrega(addr, data) {   // poe um loader na RAM e executa
    await this.cmd(1, Fdl.be(addr, data.length), [0x80]);
    for (let j = 0; j < data.length; j += 512) await this.cmd(2, [...data.subarray(j, Math.min(j + 512, data.length))], [0x80]);
    await this.cmd(3, [], [0x80]); await this.cmd(4, [], this.rom ? [0x80] : [0x80, 0x96]);
  }
  async grava(nome, data, anda) {
    await this.cmd(0x01, [...Fdl.nome(nome), ...Fdl.le32(data.length)], [0x80]);
    for (let o = 0; o < data.length; o += 4096) {
      await this.cmd(0x02, [...data.subarray(o, Math.min(o + 4096, data.length))], [0x80]);
      if (anda && ((o & 0xffff) === 0 || o + 4096 >= data.length)) anda(Math.min(o + 4096, data.length));
    }
    await this.cmd(0x03, [], [0x80]);
  }
  // Grava uma particao grande em fluxo, sem carregar tudo na memoria. 'blocos' e um async-iterador de
  // Uint8Array; 'tam' e o total. Acima de 4 GB o tamanho vai em 64 bits, como no instalador do PC.
  async gravaFluxo(nome, tam, blocos, anda) {
    const cab = tam > 0xffffffff
      ? [...Fdl.nome(nome), ...Fdl.le32(tam & 0xffffffff), ...Fdl.le32(Math.floor(tam / 0x100000000)), 0, 0, 0, 0, 0, 0, 0, 0]
      : [...Fdl.nome(nome), ...Fdl.le32(tam)];
    await this.cmd(0x01, cab, [0x80]);
    let enviado = 0, resto = new Uint8Array(0);
    for await (const parte of blocos) {
      let buf = parte;
      if (resto.length) { const j = new Uint8Array(resto.length + parte.length); j.set(resto); j.set(parte, resto.length); buf = j; }
      let o = 0;
      for (; o + 4096 <= buf.length; o += 4096) { await this.cmd(0x02, [...buf.subarray(o, o + 4096)], [0x80]); enviado += 4096; if (anda) anda(enviado); }
      resto = buf.slice(o);   // guarda o pedaco < 4096 para juntar com o proximo bloco
    }
    if (resto.length) { await this.cmd(0x02, [...resto], [0x80]); enviado += resto.length; if (anda) anda(enviado); }
    await this.cmd(0x03, [], [0x80]);
  }
  async le(nome, n) {
    await this.cmd(0x10, [...Fdl.nome(nome), ...Fdl.le32(n)], [0x80], 10000);
    const buf = new Uint8Array(n); let got = 0;
    while (got < n) { const size = Math.min(4096, n - got); const d = await this.cmd(0x11, [...Fdl.le32(size), ...Fdl.le32(got)], [0x93], 10000); if (d.length !== size) throw new Error('short read'); buf.set(d, got); got += size; }
    await this.cmd(0x12, [], [0x80], 10000); return buf;
  }
  async reinicia() { try { await this.cmd(0x05, [], [0x80], 3000); } catch (e) {} }

  /** So cumprimenta a BootROM e le a versao dela (teste de conexao; nao carrega nem grava). */
  async versao(tentativas = 20) {
    for (let t = 0; t < tentativas; t++) {
      if (this.falha) throw this.falha; await this.escreve([0x7e]);
      for (let e = 0; e < 14; e++) { await new Promise(r => setTimeout(r, 25)); const q = this.pegaQuadro(); if (q && q.cod === 0x81) return { versao: String.fromCharCode(...q.dados.filter(x => x > 31 && x < 127)) }; }
    }
    throw new Error('the Rotate did not respond');
  }
}

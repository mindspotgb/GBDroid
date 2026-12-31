// Cliente ADB pelo navegador (WebUSB), minimo: conectar + autorizar + shell + reboot.
// Serve para a pagina achar o Rotate ligado (Android normal), ler a versao, conferir o aparelho e
// reinicia-lo em fastboot sozinho — como o instalador do PC fazia com o adb.exe.
// Interface ADB: classe 0xff, subclasse 0x42, protocolo 0x01.

const CMD = { CNXN: 0x4e584e43, AUTH: 0x48545541, OPEN: 0x4e45504f, OKAY: 0x59414b4f, WRTE: 0x45545257, CLSE: 0x45534c43 };
const te = new TextEncoder(), td = new TextDecoder();

// ---- RSA do adb: assina o token (tratado como digest SHA-1) e codifica a chave publica no formato do Android ----
const SHA1_PREFIX = [0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14];
function b64urlToBig(s) { s = s.replace(/-/g, '+').replace(/_/g, '/'); const b = atob(s); let n = 0n; for (let i = 0; i < b.length; i++) n = n << 8n | BigInt(b.charCodeAt(i)); return n; }
function bigToBytes(n, len) { const o = new Uint8Array(len); for (let i = len - 1; i >= 0; i--) { o[i] = Number(n & 0xffn); n >>= 8n; } return o; }
function modpow(b, e, m) { let r = 1n; b %= m; while (e > 0n) { if (e & 1n) r = r * b % m; e >>= 1n; b = b * b % m; } return r; }

async function geraChave() {
  const k = await crypto.subtle.generateKey({ name: 'RSASSA-PKCS1-v1_5', modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: 'SHA-1' }, true, ['sign', 'verify']);
  const jwk = await crypto.subtle.exportKey('jwk', k.privateKey);
  return { n: b64urlToBig(jwk.n), d: b64urlToBig(jwk.d), e: 65537n };
}
// assinatura PKCS#1 v1.5: o token (20 bytes) ja e o "hash" SHA-1; monta o EMSA e eleva a d
function assinaToken(chave, token) {
  const k = 256, t = [...SHA1_PREFIX, ...token]; const ps = k - t.length - 3;
  const em = [0x00, 0x01, ...new Array(ps).fill(0xff), 0x00, ...t];
  let m = 0n; for (const x of em) m = m << 8n | BigInt(x);
  return bigToBytes(modpow(m, chave.d, chave.n), k);
}
// chave publica no formato mincrypt do Android (RSAPublicKey): 524 bytes + base64 + " web@gbdroid\0"
function pubAndroid(chave) {
  const n = chave.n;
  // n0inv = -1/n mod 2^32 (Newton no anel 2^32)
  let inv = 1n, x = n & 0xffffffffn; for (let i = 0; i < 32; i++) { inv = inv * (2n - x * inv) & 0xffffffffn; }
  const n0 = (0x100000000n - inv) & 0xffffffffn;
  const rr = modpow(2n, 4096n, n);   // R^2 mod n, R=2^2048
  const buf = new Uint8Array(524); const dv = new DataView(buf.buffer); let o = 0;
  dv.setUint32(o, 64, true); o += 4;          // len em palavras de 32 bits
  dv.setUint32(o, Number(n0), true); o += 4;  // n0inv
  for (let i = 0; i < 64; i++) { dv.setUint32(o, Number((n >> BigInt(32 * i)) & 0xffffffffn), true); o += 4; }   // modulus LE
  let r = rr; for (let i = 0; i < 64; i++) { dv.setUint32(o, Number(r & 0xffffffffn), true); r >>= 32n; o += 4; } // rr LE
  dv.setUint32(o, 65537, true); o += 4;       // expoente
  let s = ''; for (const b of buf) s += String.fromCharCode(b);
  return te.encode(btoa(s) + ' web@gbdroid\0');
}

export class Adb {
  static FILTRO = { classCode: 0xff, subclassCode: 0x42, protocolCode: 0x01 };
  constructor(d) { this.d = d; this.prox = 1; }
  static async escolhe() { return new Adb(await navigator.usb.requestDevice({ filters: [{ classCode: 0xff, subclassCode: 0x42, protocolCode: 0x01 }] })); }
  async abre() {
    const d = this.d; await d.open(); if (!d.configuration) await d.selectConfiguration(1);
    for (const i of d.configuration.interfaces) for (const a of i.alternates) {
      if (a.interfaceClass !== 0xff || a.interfaceSubclass !== 0x42 || a.interfaceProtocol !== 1) continue;
      await d.claimInterface(i.interfaceNumber); this.i = i.interfaceNumber;
      this.in = a.endpoints.find(e => e.direction === 'in').endpointNumber;
      this.out = a.endpoints.find(e => e.direction === 'out').endpointNumber; return;
    }
    throw new Error('ADB interface not found');
  }
  async fecha() { try { await this.d.releaseInterface(this.i); } finally { await this.d.close(); } }

  cabecalho(cmd, a0, a1, dados) {
    const h = new Uint8Array(24); const dv = new DataView(h.buffer);
    let crc = 0; if (dados) for (const b of dados) crc = (crc + b) & 0xffffffff;
    dv.setUint32(0, cmd, true); dv.setUint32(4, a0, true); dv.setUint32(8, a1, true);
    dv.setUint32(12, dados ? dados.length : 0, true); dv.setUint32(16, crc, true); dv.setUint32(20, (cmd ^ 0xffffffff) >>> 0, true);
    return h;
  }
  async envia(cmd, a0, a1, dados) {
    await this.d.transferOut(this.out, this.cabecalho(cmd, a0, a1, dados));
    if (dados && dados.length) await this.d.transferOut(this.out, dados);
  }
  async recebe() {
    let h;
    for (let t = 0; t < 5; t++) { h = await this.d.transferIn(this.in, 24); if (h.data && h.data.byteLength >= 24) break; }
    if (!h || !h.data || h.data.byteLength < 24) throw new Error('x_usb');
    const dv = new DataView(h.data.buffer, h.data.byteOffset, h.data.byteLength);
    const cmd = dv.getUint32(0, true), a0 = dv.getUint32(4, true), a1 = dv.getUint32(8, true), n = dv.getUint32(12, true);
    let dados = new Uint8Array(0);
    if (n) { const partes = []; let lido = 0; while (lido < n) { const x = await this.d.transferIn(this.in, n - lido); const b = new Uint8Array(x.data.buffer); partes.push(b); lido += b.length; } dados = partes.length === 1 ? partes[0] : partes.reduce((a, b) => { const c = new Uint8Array(a.length + b.length); c.set(a); c.set(b, a.length); return c; }); }
    return { cmd, a0, a1, dados };
  }

  /** Conecta e autoriza. Chama aoAutorizar() quando o Rotate mostrar "Permitir depuracao USB". */
  async conecta(aoAutorizar) {
    const chave = await geraChave();
    await this.envia(CMD.CNXN, 0x01000001, 256 * 1024, te.encode('host::features=shell_v2,cmd\0'));
    let pediuPub = false;
    for (let i = 0; i < 40; i++) {
      const m = await this.recebe();
      if (m.cmd === CMD.CNXN) { this.banner = td.decode(m.dados); return this.banner; }
      if (m.cmd === CMD.AUTH && m.a0 === 1) {
        if (!pediuPub) { await this.envia(CMD.AUTH, 2, 0, assinaToken(chave, [...m.dados.slice(0, 20)])); pediuPub = true; }
        else { if (aoAutorizar) aoAutorizar(); await this.envia(CMD.AUTH, 3, 0, pubAndroid(chave)); }
      }
    }
    throw new Error('ADB authorization failed');
  }

  /** Roda um comando de shell e devolve a saida (shell v1, simples). */
  async shell(cmd) {
    const local = this.prox++;
    await this.envia(CMD.OPEN, local, 0, te.encode('shell:' + cmd + '\0'));
    let saida = '', remoto = 0;
    for (let i = 0; i < 2000; i++) {
      const m = await this.recebe();
      if (m.cmd === CMD.OKAY && m.a1 === local) { remoto = m.a0; continue; }
      if (m.cmd === CMD.WRTE && m.a1 === local) { saida += td.decode(m.dados); await this.envia(CMD.OKAY, local, m.a0); continue; }
      if (m.cmd === CMD.CLSE && m.a1 === local) { await this.envia(CMD.CLSE, local, m.a0); break; }
    }
    return saida;
  }
  async prop(n) { return (await this.shell('getprop ' + n)).trim(); }
  /** Reinicia o aparelho. target: '' (normal) ou 'bootloader' (fastboot). */
  async reboot(target) { try { await this.envia(CMD.OPEN, this.prox++, 0, te.encode('reboot:' + (target || '') + '\0')); } catch (e) {} }
}

export { geraChave, assinaToken, pubAndroid };

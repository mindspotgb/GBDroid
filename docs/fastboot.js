// Fastboot pelo WebUSB: o mesmo protocolo do fastboot.exe, direto do navegador.
export class Fastboot {
  static FILTRO = {vendorId: 0x18d1, productId: 0x4ee0};
  constructor(d) { this.d = d; this.reg = []; }   // reg: registro de comandos/respostas, para diagnostico
  log(s) { this.reg.push(s); if (this.reg.length > 400) this.reg.shift(); }
  static async escolhe() { return new Fastboot(await navigator.usb.requestDevice({filters: [Fastboot.FILTRO]})); }
  async abre() {
    const d = this.d; await d.open(); if (!d.configuration) await d.selectConfiguration(1);
    for (const i of d.configuration.interfaces) for (const a of i.alternates) {
      if (a.interfaceClass !== 0xff || a.interfaceSubclass !== 0x42 || a.interfaceProtocol !== 3) continue;
      const e = t => a.endpoints.find(x => x.type === 'bulk' && x.direction === t);
      await d.claimInterface(i.interfaceNumber); this.i = i.interfaceNumber; this.in = e('in').endpointNumber; this.out = e('out').endpointNumber; return;
    }
    throw new Error('interface fastboot');
  }
  async fecha() { try { await this.d.releaseInterface(this.i); } finally { await this.d.close(); } }
  async manda(c) {   // INFO traz avisos; OKAY e DATA encerram; FAIL e erro
    this.log('> ' + c);
    const r = await this.d.transferOut(this.out, new TextEncoder().encode(c)); if (r.status !== 'ok') throw new Error('envio: ' + r.status);
    for (const info = [];;) {
      const x = await this.d.transferIn(this.in, 256); if (x.status !== 'ok') throw new Error('leitura: ' + x.status);
      const s = new TextDecoder().decode(x.data), k = s.slice(0, 4), v = s.slice(4);
      this.log('< ' + s);
      if (k === 'INFO') info.push(v); else if (k === 'OKAY' || k === 'DATA') return {k, v, info}; else throw new Error(v || s);
    }
  }
  async var(n) { try { return (await this.manda('getvar:' + n)).v.trim(); } catch (e) { return ''; } }

  /** Envia bytes: "download:<tam hex>" -> DATA, depois os dados em blocos; termina em OKAY. onProgress(enviado). */
  async download(dados, onProgress) {
    const r = await this.manda('download:' + dados.length.toString(16).padStart(8, '0'));
    if (r.k !== 'DATA') throw new Error('download: ' + r.v);
    const esperado = parseInt(r.v.trim(), 16);   // o aparelho diz quantos bytes aceita; tem de ser o tamanho exato
    if (esperado !== dados.length) { this.log('! DATA ' + esperado + ' != ' + dados.length); throw new Error('download tamanho ' + esperado); }
    for (let o = 0; o < dados.length; o += 1 << 20) {
      const p = dados.subarray(o, Math.min(o + (1 << 20), dados.length));
      const x = await this.d.transferOut(this.out, p); if (x.status !== 'ok') throw new Error('envio: ' + x.status);
      if (onProgress) onProgress(Math.min(o + (1 << 20), dados.length));
    }
    // depois dos dados o aparelho responde OKAY (ou FAIL)
    for (;;) { const x = await this.d.transferIn(this.in, 256); const s = new TextDecoder().decode(x.data); this.log('<< ' + s);
      if (s.startsWith('OKAY')) return; if (s.startsWith('INFO')) continue; throw new Error('download: ' + s.slice(4)); }
  }
  /** Grava na particao o que foi enviado por download. */
  async flash(part) { return this.manda('flash:' + part); }
  async setActive(slot) { return this.manda('set_active:' + slot); }
  async reboot() { try { await this.manda('reboot'); } catch (e) {} }
  async rebootBootloader() { try { await this.manda('reboot-bootloader'); } catch (e) {} }
}

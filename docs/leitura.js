// Leitura do Rotate para diagnostico: nenhum comando que grave em particao chega ao cabo.
import { Fdl } from './fdl.js';
const CARGAS = [0x5500, 0x9EFFFE00];                       // FDL1 e FDL2 vao para a memoria RAM e somem ao reiniciar
const LEITURA = new Set([0x00, 0x05, 0x10, 0x11, 0x12]);   // conectar, reiniciar, abrir/ler/fechar leitura
export class SoLeitura extends Fdl {
  constructor(p) { super(p); this.cargas = 0; this.naRam = false; this.anda = () => {}; }
  static async escolhe() { return new SoLeitura(await navigator.serial.requestPort({ filters: [Fdl.FILTRO] })); }
  async cmd(cod, dados = [], ok, ms) {
    if (cod === 0x01) {
      const fim = dados.length === 8 ? ((dados[0] << 24 | dados[1] << 16 | dados[2] << 8 | dados[3]) >>> 0) : -1;
      if (this.cargas >= 2 || fim !== CARGAS[this.cargas]) throw new Error('write blocked');
      this.naRam = true;
    } else if (cod >= 0x02 && cod <= 0x04) {
      if (!this.naRam) throw new Error('write blocked');
      if (cod === 0x04) { this.naRam = false; this.cargas++; }
    } else if (!LEITURA.has(cod)) throw new Error('command blocked: 0x' + cod.toString(16));
    return super.cmd(cod, dados, ok, ms);
  }
  async grava() { throw new Error('write blocked'); }
  async gravaFluxo() { throw new Error('write blocked'); }
  async le(nome, n) { this.anda(nome); return super.le(nome, n); }
}

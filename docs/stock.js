// Voltar ao Android original, pelo navegador (modo de atualizacao / FDL). Porte de VoltaStock/Pac.cs/
// GravaStock do instalador do PC. Baixa o firmware oficial (.pac) do Drive por partes (Range), confere
// o cabecalho, carrega FDL1/FDL2 e grava as particoes do stock no lado B; por fim pede ao recovery que
// apague os dados. O .pac NAO e redistribuido — vem do link oficial da Anbernic (Gamma).

import { shaHex } from './desbloqueio.js';

export const STOCK_PAC = {
  url: 'https://drive.usercontent.google.com/download?export=download&confirm=t&id=1dPmJk1nY9gvTtups1CF1hXQ-WHGoiF3P',
  bytes: 6674491170,
  sha256: 'e86c9fc1ee76b884a9ce2a9c7d14624cd1ac2e2af241b3f2b6e35a705ff75382',
};
// id no .pac -> particao no aparelho (A/B no lado b; super e as telas sao unicos). Igual ao instalador.
const STOCK = [
  ['SUPER', 'super'], ['VBMETA_B', 'vbmeta_b'], ['VBMETA_SYSTEM_B', 'vbmeta_system_b'], ['VBMETA_VENDOR_B', 'vbmeta_vendor_b'],
  ['VBMETA_PRODUCT_B', 'vbmeta_product_b'], ['VBMETA_SYSTEM_EXT_B', 'vbmeta_system_ext_b'], ['BOOT_B', 'boot_b'], ['DTBO_B', 'dtbo_b'], ['VENDORBOOT_B', 'vendor_boot_b'],
  ['BOOTLOGO', 'logo'], ['FASTBOOT_LOGO', 'fbootlogo'],
];
const TABELA = 0x84C, PASSO = 2580, HICAB = 0x434;
const u32 = (d, o) => (d[o] | d[o + 1] << 8 | d[o + 2] << 16 | d[o + 3] << 24) >>> 0;

// Le um trecho do .pac. Se 'origem' (um File/Blob escolhido pelo usuario) vier, le dele -- confiavel e sem
// depender do Google Drive; senao, baixa por Range do Drive (pode cair em arquivo grande).
async function trecho(off, len, origem) {
  if (origem) return new Uint8Array(await origem.slice(off, off + len).arrayBuffer());
  const r = await fetch(STOCK_PAC.url, { headers: { Range: `bytes=${off}-${off + len - 1}` } });
  if (!(r.status === 206 || r.status === 200)) throw new Error('firmware ' + r.status);
  return new Uint8Array(await r.arrayBuffer());
}

/** Le a tabela do .pac a partir do cabecalho (so os primeiros ~1,2 MB). Devolve {id:{offset,bytes}}. */
export function leTabela(cab) {
  if (cab.length < HICAB + 8) throw new Error('invalid .pac file');
  const n = u32(cab, HICAB), lista = u32(cab, HICAB + 4);
  if (n <= 0 || n > 4096 || lista < TABELA || lista + n * PASSO > cab.length) throw new Error('invalid .pac file');
  const itens = {}; let pos = lista + n * PASSO;
  for (let i = 0; i < n; i++) {
    const b = lista + i * PASSO;
    let id = ''; for (let k = 0; k < 256; k += 2) { const c = cab[b + 4 + k] | cab[b + 4 + k + 1] << 8; if (!c) break; id += String.fromCharCode(c); }
    const bytes = u32(cab, b + 0x604) + u32(cab, b + 0x5fc) * 0x100000000;
    itens[id.toUpperCase()] = { offset: pos, bytes }; pos += bytes;
  }
  return itens;
}

/** misc do stock (ja aponta para o lado B) com o pedido ao recovery para apagar /data. */
export function pedeLimpeza(misc) {
  const m = misc.slice(); m.fill(0, 0, 832);
  const cmd = new TextEncoder().encode('boot-recovery'), rec = new TextEncoder().encode('recovery\n--wipe_data\n');
  m.set(cmd, 0); m.set(rec, 64); return m;   // bootloader_message: comando em 0, recovery em 64
}

// quantos bytes por janela ao baixar o super (nao cabe na memoria inteiro)
const JANELA = 8 << 20;
async function* blocosDe(it, origem) {
  let o = it.offset; const fim = it.offset + it.bytes;
  while (o < fim) { const n = Math.min(JANELA, fim - o); yield await trecho(o, n, origem); o += n; }
}

/**
 * Volta ao Android original. fdl ja aberto. diz(etapa, frac). Grava e confere cada particao; por fim
 * grava o misc de limpeza. NAO reinicia sozinho aqui (quem chama decide), para o teste poder parar antes.
 */
export async function voltaStock(fdl, diz, origem) {
  diz('baixando', 0);
  if (origem && origem.size !== STOCK_PAC.bytes) throw new Error('x_arquivo|' + (origem.name || 'firmware .pac'));
  const cab = await trecho(0, 1200000, origem);
  if (!origem && cab[0] === 0x3c) throw new Error('firmware html');
  const itens = leTabela(cab);
  for (const [id] of STOCK) if (!itens[id] || !itens[id].bytes) throw new Error('missing in .pac: ' + id);
  if (!itens['FDL'] || !itens['FDL2'] || !itens['MISC']) throw new Error('missing in .pac: FDL/FDL2/MISC');
  const fdl1 = await trecho(itens['FDL'].offset, itens['FDL'].bytes, origem);
  const fdl2 = await trecho(itens['FDL2'].offset, itens['FDL2'].bytes, origem);
  await fdl.ola(); await fdl.carrega(0x5500, fdl1);
  fdl.modo(false); await fdl.ola(); await fdl.carrega(0x9EFFFE00, fdl2);
  const total = STOCK.reduce((s, [id]) => s + itens[id].bytes, 0); let base = 0;
  for (const [id, part] of STOCK) {
    const it = itens[id]; const b0 = base;
    diz('gravando', base / total, part);
    await fdl.gravaFluxo(part, it.bytes, blocosDe(it, origem), n => diz('gravando', (b0 + n) / total, part));
    base += it.bytes;
  }
  // confere o 1o MB de cada particao (a leitura por FDL e lenta; o resto o aparelho valida ao ligar)
  for (const [id, part] of STOCK) {
    const it = itens[id]; const n = Math.min(it.bytes, 1 << 20);
    const certo = await trecho(it.offset, n, origem); const lido = await fdl.le(part, n);
    for (let i = 0; i < n; i++) if (lido[i] !== certo[i]) throw new Error('write verification failed: ' + part);
  }
  // misc de limpeza
  const misc = pedeLimpeza(await trecho(itens['MISC'].offset, itens['MISC'].bytes, origem));
  await fdl.grava('misc', misc);
  const v = await fdl.le('misc', misc.length); for (let i = 0; i < misc.length; i++) if (v[i] !== misc[i]) throw new Error('write verification failed: misc');
  diz('pronto', 1);
}

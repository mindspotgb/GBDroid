// Desbloqueio do bootloader do Rotate (T618/UMS512), portado fielmente do Desbloqueio.cs do instalador.
// Opera sobre o SPL e o U-Boot lidos do proprio aparelho; nenhum binario de terceiros e distribuido.
// A BootROM so confere o hash DHTB do SPL, nao a assinatura RSA: anula as 4 verificacoes RSA e recalcula o
// hash; no U-Boot aplica 7 patches que o deixam destravado e pulam a AVB (derivados do UnisocBypass, MIT).

const VERIFY_FAIL = [0x60, 0x00, 0x00, 0x34, 0xA0, 0x00, 0x80, 0x52];   // cbz w0,.+8 ; mov w0,#5
const NOP = [0x1F, 0x20, 0x03, 0xD5];                                   // D503201F
// [code_off, orig, new, mascara] -- os 7 patches do U-Boot
const UBOOT = [
  [0x78c98, 0x34000060, 0x14000003, 0xFFFFFFFF],
  [0x20330, 0x90001080, 0x52800000, 0x9F00001F],
  [0x20334, 0xA9BE7BFD, 0xD65F03C0, 0xFF80FFFF],
  [0x20288, 0xD00003A0, 0xD503201F, 0x9F00001F],
  [0x2028c, 0x9118E400, 0xD503201F, 0xFFC003FF],
  [0x20290, 0x97FFBBA4, 0xD503201F, 0xFC000000],
  [0x20fec, 0xB9400001, 0x52800041, 0xFFFFFFFF],
];

const u32 = (d, o) => (d[o] | d[o + 1] << 8 | d[o + 2] << 16 | d[o + 3] << 24) >>> 0;
const p32 = (d, o, v) => { d[o] = v; d[o + 1] = v >>> 8; d[o + 2] = v >>> 16; d[o + 3] = v >>> 24; };
function u64(d, o) { let v = 0n; for (let i = 7; i >= 0; i--) v = (v << 8n) | BigInt(d[o + i]); return Number(v); }

async function sha256(bytes) { return new Uint8Array(await crypto.subtle.digest('SHA-256', bytes)); }
export async function shaHex(bytes) { return [...await sha256(bytes)].map(x => x.toString(16).padStart(2, '0')).join(''); }

function acha(d, alvo, ini, fim) {
  for (let i = ini; i <= fim - alvo.length; i++) { let k = 0; while (k < alvo.length && d[i + k] === alvo[k]) k++; if (k === alvo.length) return i; }
  return -1;
}
async function dhtb(d) {   // recalcula o hash DHTB (e o do SIMGHDR por offset fixo) do payload
  if (d.length < 0x38 || d[0] !== 0x44 || d[1] !== 0x48 || d[2] !== 0x54 || d[3] !== 0x42) throw new Error('uboot');
  const tam = u64(d, 0x30), ini = 0x200; if (ini + tam > d.length) throw new Error('uboot');
  const h = await sha256(d.subarray(ini, ini + tam)); d.set(h, 0x08);
  const sim = ini + tam, m = [0x53, 0x49, 0x4d, 0x47, 0x48, 0x44, 0x52, 0];
  if (sim + 0x18C <= d.length && m.every((x, i) => d[sim + i] === x)) d.set(h, sim + 0x16C);
}

/** A mesma peca sem o que sobrou de uma gravacao anterior depois do fim dela (codigo + 0x2b4 de assinatura): a particao e maior
 *  que a peca, e um firmware antigo maior deixa restos ali. Nao decide nada: quem chama so aceita se o SHA final for um dos provados. */
export function semSobras(d) {
  const r = Uint8Array.from(d); if (r.length < 0x38) return r;
  const fim = 0x200 + u64(r, 0x30) + 0x2b4; if (fim < r.length) r.fill(0, fim);
  return r;
}

/** U-Boot destravado a partir do stock. parcial: aceita trechos que uma gravacao cortada ja trocou. */
export async function uboot(stock, parcial = false) {
  const d = Uint8Array.from(stock);
  if (d.length < 4 || d[0] !== 0x44 || d[1] !== 0x48 || d[2] !== 0x54 || d[3] !== 0x42) throw new Error('uboot');
  const tam = u64(d, 0x30);
  for (const [off0, orig, novo, msk] of UBOOT) {
    const off = 0x200 + off0; if (off + 4 > 0x200 + tam) throw new Error('uboot');
    if (((u32(d, off) & msk) >>> 0) !== ((orig & msk) >>> 0) && !(parcial && u32(d, off) === (novo >>> 0))) throw new Error('uboot');
    p32(d, off, novo >>> 0);
  }
  await dhtb(d); return d;
}

/** Quanto do comeco do uboot basta ler para saber se ele esta destravado (cobre os 7 pontos). */
export const UBOOT_PONTOS = 0x80000;
/** 'yes' = os 7 pontos trocados; 'no' = os 7 de fabrica; '' = outra coisa (vazio, parcial ou outra versao). */
export function destravado(d) {
  if (d.length < UBOOT_PONTOS || d[0] !== 0x44 || d[1] !== 0x48 || d[2] !== 0x54 || d[3] !== 0x42) return '';
  const v = UBOOT.map(([off]) => u32(d, 0x200 + off));
  if (UBOOT.every(([, , n], i) => v[i] === (n >>> 0))) return 'yes';
  return UBOOT.every(([, o, , m], i) => ((v[i] & m) >>> 0) === ((o & m) >>> 0)) ? 'no' : '';
}

/** Retrato do bootloader lido, so para o relatorio de erro: identifica a revisao sem expor dado pessoal. Nao decide nada. */
export async function retrato(s, u) {
  const um = async (nome, d, conta) => {
    try {
      if (acha(d, [0x44, 0x48, 0x54, 0x42], 0, 4) !== 0) return nome + ': ' + await shaHex(d) + ' | no DHTB';
      const tam = u64(d, 0x30), fim = 0x200 + tam; if (fim > d.length) return nome + ': ' + await shaHex(d) + ' | invalid size';
      const h = await sha256(d.subarray(0x200, fim)), ok = h.every((x, i) => x === d[8 + i]);
      return `${nome}: ${await shaHex(d)} | code ${tam} | hash ${ok ? 'ok' : 'MISMATCH'} | ${conta(d, fim)}`;
    } catch (e) { return nome + ': ' + (e && e.message || e); }
  };
  const verificacoes = (d, fim) => { let n = 0; for (let i = acha(d, VERIFY_FAIL, 0x200, fim); i >= 0; i = acha(d, VERIFY_FAIL, i + 1, fim)) n++; return `checks ${n}/4`; };
  const pontos = (d, fim) => {
    let orig = 0, novo = 0;
    for (const [off, o, n, m] of UBOOT) { if (0x200 + off + 4 > fim) continue; const v = u32(d, 0x200 + off); if (v === (n >>> 0)) novo++; else if (((v & m) >>> 0) === ((o & m) >>> 0)) orig++; }
    const i = acha(d, [...'U-Boot 20'].map(c => c.charCodeAt(0)), 0x200, fim); let txt = '';
    if (i >= 0) for (let k = i; k < i + 80 && d[k] > 31 && d[k] < 127; k++) txt += String.fromCharCode(d[k]);
    return `patch points: original ${orig}/7, patched ${novo}/7 | ${txt || 'no version'}`;
  };
  return [await um('splloader', s, verificacoes), await um('uboot_b', u, pontos)];
}

/** SPL com as 4 verificacoes RSA anuladas, a partir do stock (splloader). */
export async function spl(stock) {
  const d = Uint8Array.from(stock);
  if (d.length < 0x34 || d[0] !== 0x44 || d[1] !== 0x48 || d[2] !== 0x54 || d[3] !== 0x42) throw new Error('spl');
  const lo = 0x200, hi = 0x200 + u32(d, 0x30); if (hi > d.length) throw new Error('spl');
  let achados = 0;
  for (let i = acha(d, VERIFY_FAIL, lo, hi); i >= 0; i = acha(d, VERIFY_FAIL, i + 1, hi)) {
    const bloco = i - 4; for (let k = 0; k < 4; k++) d.set(NOP, bloco + k * 4); achados++;
  }
  if (achados !== 4) throw new Error('spl');
  const h = await sha256(d.subarray(lo, hi)); d.set(h, 0x08);                 // hash DHTB
  const j = acha(d, [0x00, 0x01, 0x00, 0x01], hi, Math.min(d.length, hi + 0x400)); if (j < 0) throw new Error('spl');
  d.set(h, j + 4 + 256);                                                       // hash guardado no SIMGHDR
  return d;
}

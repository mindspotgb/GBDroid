// Gravacao do GBDroid pelo navegador: le o GBDroid-<versao>.zip escolhido, confere cada imagem por
// SHA-256 e grava cada particao por fastboot, em partes do tamanho que o aparelho aceita (max-download-size).
// A lista do que gravar e a soma de cada arquivo vem de pacote.json, o mesmo que vai dentro do .exe hoje.

import {shaHex} from './desbloqueio.js';

// --- leitura de um .zip sem extrair tudo: acha a entrada e a descomprime em memoria ---
// Usa o DecompressionStream nativo do navegador (deflate-raw) para os dados comprimidos.
async function entradaZip(blob, nome) {
  const tam = blob.size, fim = Math.min(tam, 65557);   // EOCD + comentario max
  const cauda = new Uint8Array(await blob.slice(tam - fim).arrayBuffer());
  let eo = -1; for (let i = cauda.length - 22; i >= 0; i--) if (cauda[i] === 0x50 && cauda[i + 1] === 0x4b && cauda[i + 2] === 5 && cauda[i + 3] === 6) { eo = i; break; }
  if (eo < 0) throw new Error('x_zip|');
  const dv = new DataView(cauda.buffer);
  let n = dv.getUint16(eo + 10, true), cd = dv.getUint32(eo + 16, true), cdTam = dv.getUint32(eo + 12, true);
  // ZIP64, para o caso de o zip passar de 4 GB
  if (cd === 0xffffffff || n === 0xffff) {
    let z = -1; for (let i = eo - 20; i >= 0; i--) if (cauda[i] === 0x50 && cauda[i + 1] === 0x4b && cauda[i + 2] === 6 && cauda[i + 3] === 7) { z = i; break; }
    if (z < 0) throw new Error('x_zip|');
    const off = Number(dv.getBigUint64(z + 8, true)); const loc = new DataView(await blob.slice(off, off + 56).arrayBuffer());
    n = Number(loc.getBigUint64(32, true)); cd = Number(loc.getBigUint64(48, true));
  }
  const dir = new DataView(await blob.slice(cd, cd + cdTam + 64 * n).arrayBuffer()); let p = 0;
  for (let i = 0; i < n; i++) {
    if (dir.getUint32(p, true) !== 0x02014b50) throw new Error('x_zip|');
    const metodo = dir.getUint16(p + 10, true), comp = dir.getUint32(p + 20, true), cru = dir.getUint32(p + 24, true);
    const nl = dir.getUint16(p + 28, true), el = dir.getUint16(p + 30, true), cl = dir.getUint16(p + 32, true);
    let lh = dir.getUint32(p + 42, true); const nomeE = new TextDecoder().decode(new Uint8Array(dir.buffer, p + 46, nl));
    if (nomeE === nome) {
      // o cabecalho local pode ter outro tamanho de 'extra' que o central; le os 30 bytes fixos
      const lhv = new DataView(await blob.slice(lh, lh + 30).arrayBuffer());
      const inicio = lh + 30 + lhv.getUint16(26, true) + lhv.getUint16(28, true);
      const dados = blob.slice(inicio, inicio + comp);
      return {metodo, cru, dados};
    }
    p += 46 + nl + el + cl;
  }
  throw new Error('x_arquivo|' + nome);
}

/** Le uma imagem do zip para memoria, conferindo o tamanho cru. onProgress(feito,total) acompanha a descompactacao. */
export async function leImagem(blob, nome, bytes, onProgress) {
  const e = await entradaZip(blob, nome);
  if (e.metodo === 0) {
    const buf = new Uint8Array(await e.dados.arrayBuffer());
    if (buf.length !== bytes) throw new Error('x_arquivo|' + nome); if (onProgress) onProgress(bytes, bytes); return buf;
  }
  if (e.metodo !== 8) throw new Error('unsupported zip method ' + e.metodo);
  // descomprime em streaming, montando o buffer e reportando o progresso (o super demora alguns segundos)
  const buf = new Uint8Array(bytes); let n = 0; let ult = 0;
  const r = e.dados.stream().pipeThrough(new DecompressionStream('deflate-raw')).getReader();
  for (;;) {
    const { value, done } = await r.read(); if (done) break;
    if (n + value.length > bytes) throw new Error('x_arquivo|' + nome);
    buf.set(value, n); n += value.length;
    if (onProgress && (n - ult > (1 << 23) || n === bytes)) { ult = n; onProgress(n, bytes); await new Promise(f => setTimeout(f)); }
  }
  if (n !== bytes) throw new Error('x_arquivo|' + nome);
  return buf;
}

const SPARSE_MAGIC = 0xed26ff3a;
export const ehSparse = d => d.length >= 4 && (d[0] | d[1] << 8 | d[2] << 16 | d[3] << 24) >>> 0 === SPARSE_MAGIC;

/** Expande um sparse para bytes CRUS (o que o FDL grava), em blocos, sem montar tudo na memoria de uma vez.
 *  Devolve { tam, blocos }: tam e o tamanho raw total da particao; blocos e um async-iterador de Uint8Array.
 *  raw -> os proprios bytes; fill -> o padrao repetido; dontcare -> zeros (regioes nao usadas do super). */
export function cruDeSparse(d) {
  const { blk, chunks } = leSparse(d);
  const totalBlocos = chunks.reduce((s, c) => s + c.blocos, 0);
  const tam = totalBlocos * blk;
  async function* gen() {
    const passo = Math.max(1, (8 << 20) / blk | 0);   // ate ~8 MB por pedaco em fill/dontcare
    for (const c of chunks) {
      if (c.tipo === 'raw') { yield c.dados; }
      else if (c.tipo === 'fill') {
        let n = c.blocos;
        while (n > 0) { const k = Math.min(passo, n); const b = new Uint8Array(k * blk); for (let o = 0; o < b.length; o += 4) b.set(c.fill, o); yield b; n -= k; }
      } else { // dontcare
        let n = c.blocos;
        while (n > 0) { const k = Math.min(passo, n); yield new Uint8Array(k * blk); n -= k; }
      }
    }
  }
  return { tam, blocos: gen() };
}

/** Grava uma particao por fastboot, em partes de 'maxDownload' bytes (cada parte: download + flash). */
export async function gravaParticao(fb, particao, dados, maxDownload, anda) {
  // Limita cada parte a 256 MB (mesmo se max-download-size for 640 MB): reduz o tempo em que o U-Boot
  // bloqueia o USB escrevendo na eMMC (~5-7 s em vez de ~20 s), evitando quedas do WinUSB no Windows.
  const limite = Math.min(maxDownload || 0x8000000, 0x10000000);
  if (dados.length <= limite) { await fb.download(dados, n => anda && anda(n)); await fb.flash(particao); if (anda) anda(dados.length); return; }
  // imagem grande (o super): reparte o sparse em sparses menores, como faz o fastboot.exe. O aparelho junta.
  const entrada = ehSparse(dados) ? leSparse(dados) : [{ tipo: 'raw', blocos: Math.ceil(dados.length / 4096), dados }];
  let base = 0;   // bytes crus ja gravados antes desta parte
  for (const { buf, feito } of reparte(entrada, limite)) {
    // durante o envio da parte, anda a barra dentro da faixa [base, feito] (senao parece travada ~17s por parte)
    await fb.download(buf, enviado => { if (anda) anda(base + (enviado / buf.length) * (feito - base)); });
    await fb.flash(particao); if (anda) anda(feito); base = feito;
  }
}

// Le os chunks de um sparse: {tipo, blocos, dados?} na ordem. tipo: raw | fill | dontcare.
function leSparse(d) {
  const dv = new DataView(d.buffer, d.byteOffset);
  const blk = dv.getUint32(12, true), nch = dv.getUint32(20, true); let o = dv.getUint16(8, true);
  const chunks = [];
  for (let i = 0; i < nch; i++) {
    const t = dv.getUint16(o, true), blocos = dv.getUint32(o + 4, true), tot = dv.getUint32(o + 8, true);
    if (t === 0xcac1) chunks.push({ tipo: 'raw', blocos, dados: d.subarray(o + 12, o + tot) });
    else if (t === 0xcac2) chunks.push({ tipo: 'fill', blocos, fill: d.subarray(o + 12, o + 16) });
    else if (t === 0xcac3) chunks.push({ tipo: 'dontcare', blocos });
    else throw new Error('unknown sparse chunk ' + t.toString(16));
    o += tot;
  }
  return { blk, chunks };
}

// Reparte os chunks em varios sparse, cada um <= limite. Cada parte comeca com um dontcare ate a sua
// posicao absoluta; vazios no meio de uma parte viram um dontcare interno, para nao mover os dados seguintes.
function* reparte({ blk, chunks }, limite) {
  const porParte = Math.floor((limite - 28 - 12 - 12) / blk) * blk;   // bytes crus de raw por parte (fora cabecalho e 1 skip)
  const totalBlocos = chunks.reduce((s, c) => s + c.blocos, 0);
  let posBloco = 0, feitoBytes = 0;
  let acc = [], accRaw = 0, accInicio = 0;   // chunks desta parte, bytes crus nela, bloco absoluto de inicio

  const descarrega = function* () {
    while (acc.length && acc[acc.length - 1].tipo === 'dontcare') acc.pop();   // vazio no fim nao viaja
    if (acc.length) yield { buf: montaSparse(blk, totalBlocos, accInicio, acc), feito: feitoBytes };
    acc = []; accRaw = 0;
  };

  for (const c of chunks) {
    if (c.tipo === 'dontcare') { if (acc.length) acc.push({ tipo: 'dontcare', blocos: c.blocos }); posBloco += c.blocos; continue; }
    if (c.tipo === 'fill') {
      if (acc.length && accRaw + 16 > porParte) yield* descarrega();
      if (!acc.length) accInicio = posBloco;
      acc.push({ tipo: 'fill', blocos: c.blocos, fill: c.fill }); posBloco += c.blocos; feitoBytes += c.blocos * blk; continue;
    }
    // raw: fatia se passar do que cabe na parte
    let off = 0; const total = c.dados.length;
    while (off < total) {
      const cabe = porParte - accRaw;
      if (cabe < blk) { yield* descarrega(); continue; }
      if (!acc.length) accInicio = posBloco + off / blk;
      const n = Math.min(cabe, total - off);
      acc.push({ tipo: 'raw', blocos: n / blk, dados: c.dados.subarray(off, off + n) });
      accRaw += n; off += n; feitoBytes += n;
      if (accRaw >= porParte) yield* descarrega();
    }
    posBloco += c.blocos;
  }
  yield* descarrega();
}

// Monta um sparse COMPLETO da particao: (dontcare ate 'inicio') + chunks desta parte + (dontcare ate o fim).
// O bootloader exige que a soma dos blocos de todos os chunks seja igual ao total da particao (total_blks),
// senao recusa com "Write simg fail". Por isso cada parte precisa do vazio no comeco E no fim.
function montaSparse(blk, totalBlocos, inicio, chunks) {
  const skip = inicio > 0 ? 1 : 0;
  const blocosChunks = chunks.reduce((s, c) => s + c.blocos, 0);
  const sobra = totalBlocos - inicio - blocosChunks;   // blocos vazios apos esta parte, ate o fim da particao
  const fim = sobra > 0 ? 1 : 0;
  let tam = 28 + skip * 12 + fim * 12;
  for (const c of chunks) tam += 12 + (c.tipo === 'raw' ? c.dados.length : c.tipo === 'fill' ? 4 : 0);
  const buf = new Uint8Array(tam); const dv = new DataView(buf.buffer);
  dv.setUint32(0, SPARSE_MAGIC, true); dv.setUint16(4, 1, true); dv.setUint16(8, 28, true); dv.setUint16(10, 12, true);
  dv.setUint32(12, blk, true); dv.setUint32(16, totalBlocos, true); dv.setUint32(20, skip + chunks.length + fim, true);
  let p = 28;
  if (skip) { dv.setUint16(p, 0xcac3, true); dv.setUint32(p + 4, inicio, true); dv.setUint32(p + 8, 12, true); p += 12; }
  for (const c of chunks) {
    if (c.tipo === 'raw') { dv.setUint16(p, 0xcac1, true); dv.setUint32(p + 4, c.blocos, true); dv.setUint32(p + 8, 12 + c.dados.length, true); buf.set(c.dados, p + 12); p += 12 + c.dados.length; }
    else if (c.tipo === 'fill') { dv.setUint16(p, 0xcac2, true); dv.setUint32(p + 4, c.blocos, true); dv.setUint32(p + 8, 16, true); buf.set(c.fill, p + 12); p += 16; }
    else { dv.setUint16(p, 0xcac3, true); dv.setUint32(p + 4, c.blocos, true); dv.setUint32(p + 8, 12, true); p += 12; }
  }
  if (fim) { dv.setUint16(p, 0xcac3, true); dv.setUint32(p + 4, sobra, true); dv.setUint32(p + 8, 12, true); p += 12; }
  return buf;
}

/**
 * Confere e grava todo o plano (lista de {particao, arquivo, bytes, sha256}) a partir do zip.
 * diz(etapa, nome, frac): etapa in 'abrindo'|'conferindo'|'gravando'; frac e o progresso 0..1 da etapa.
 */
export async function instala(fb, blob, plano, maxDownload, diz, cache) {
  const total = plano.reduce((s, p) => s + p.bytes, 0);
  // 1) abre e confere cada imagem antes de gravar nada (reaproveita cache se retomando apos queda de USB)
  const imagens = (cache && cache.imagens) || {};
  const gravou = (cache && cache.gravou) || new Set();
  if (cache) { cache.imagens = imagens; cache.gravou = gravou; }
  let prep = 0;
  for (const p of plano) {
    if (!imagens[p.arquivo]) {
      const buf = await leImagem(blob, p.arquivo, p.bytes, n => diz('abrindo', p.arquivo, (prep + n) / total));
      diz('conferindo', p.arquivo, (prep + p.bytes) / total);
      if (await shaHex(buf) !== p.sha256) throw new Error('x_arquivo|' + p.arquivo);
      imagens[p.arquivo] = buf;
    }
    prep += p.bytes; diz('abrindo', p.arquivo, prep / total);
  }
  // 2) grava na ordem dada (pula particoes que ja retornaram OKAY antes de uma queda de USB)
  let feito = 0;
  for (const p of plano) {
    const base = feito;
    if (!gravou.has(p.particao)) {
      try { await gravaParticao(fb, p.particao, imagens[p.arquivo], maxDownload, n => diz('gravando', p.particao, (base + n) / total)); }
      catch (e) { throw new Error(p.particao + ': ' + e.message); }
      gravou.add(p.particao);
      await new Promise(r => setTimeout(r, 150));   // respiro curto entre particoes para o gadget USB do U-Boot
    }
    feito += p.bytes; diz('gravando', p.particao, feito / total);
  }
}

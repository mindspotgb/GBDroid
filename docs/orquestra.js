// Orquestra a instalacao pelo navegador, ligando fastboot.js, fdl.js, grava.js e desbloqueio.js.
// Mesma logica provada no instalador do PC: achar o estado, conferir cada imagem por SHA-256 e gravar.
// Nenhuma gravacao acontece sem o usuario clicar no botao da acao destrutiva correspondente.

import { Fastboot } from './fastboot.js';
import { Fdl } from './fdl.js?v=2';
import { instala as gravaImagens, leImagem, ehSparse, cruDeSparse } from './grava.js';
import { spl as corrigeSpl, uboot as corrigeUboot, semSobras, retrato, destravado, UBOOT_PONTOS, shaHex } from './desbloqueio.js?v=3';

// SHA-256 ja provados do bootloader destravado (iguais aos do instalador do PC). O U-Boot aceita mais de
// um resultado porque ha revisoes de fabrica que so diferem na data de compilacao (os 7 patches e o codigo
// sao identicos, conferidos offset a offset): cada SHA aqui foi gerado a partir do stock real do aparelho.
const SPL_PRONTO = '8228762b753083f190e73a3e02f02f2ce2d4e3aa7a5ae434863702c1b9d01ad0';
const UBOOT_PRONTOS = new Set([
  '011e3a6e3f88ba9d087b16a8cb378a8203b03858544f75e7effda2e806974a49',   // stock V1.44 (build Jun 21 2026)
  'f378a41e189e1316cdc38fe0121316187ad95480599c1f05bb0ef4bef3354304',   // revisao do uboot 81d16896 (build May 15 2026) -- so a data difere
]);
// Bootloader de cada lado, so para o relatorio de erro: [destravado ('yes'|'no'|''), de onde veio]. O fastboot do
// Rotate nao informa isso; quem sabe e o Android (so o lado em uso) e o FDL (os dois).
export const lados = { a: null, b: null };
async function leLado(fdl, l) { try { lados[l] = [destravado(await fdl.le('uboot_' + l, UBOOT_PONTOS)), 'read from device']; } catch { lados[l] = null; } }

// O que o bootloader anotou ao recusar uma imagem (so as linhas de verificacao, sem dado pessoal), para o relatorio de erro.
export const recusas = [];
const RECUSA = /uboot_vboot_verify_img\(\) return error[ -~]*|check dual backup hash failed[ -~]*|check image failed[ -~]*|check vbmeta sprd sign[ -~]*/g;
export const leRecusas = d => (new TextDecoder('latin1').decode(d).match(RECUSA) || []).slice(-6);
// a0=-11: o TrustOS travou, sem dizer por que (issue 10). So nesse caso o relatorio leva tambem o que o U-Boot anotou sobre
// memoria, area segura (RPMB) e lado, uma vez cada, e se as pecas da area segura do lado B sao as da V1.44. So leitura.
const PISTA = /androidboot\.ddrsize(?:\.range)?=[\w,.-]+|dram_size_inMB:\d+|ANDROID: (?:Booting slot|check rollback|slot \d+ rolling)[ -~]*|TOS_PANIC_MODE|Reboot into tos_panic|\w*:? ?(?:rpmb (?:size|unwritten|read blk|key)|get rpmb|write rpmb key|init imgversion|init modemimgver)[ -~]*|invalid sprd imgversion[ -~]*|set_root_of_trust failed|uboot_set_root_of_trust\(\) return error[ -~]*|Initializing Trusty[ -~]*failed[ -~]*/g;
export const lePistas = d => [...new Set((new TextDecoder('latin1').decode(d).match(PISTA) || []).map(x => x.trim().slice(0, 100)))].slice(-20);
const SEGURAS = {   // particao: [tamanho do codigo, SHA-256 do codigo na V1.44] (a assinatura, depois do codigo, muda de um lado para o outro)
  trustos_b: [0x3539b0, '8e65a52439b533f3e79483f6f19781ec618bd7c6d88e1e5c7b7fe29c3fce3268'],
  teecfg_b: [0x1e000, '481f738d47d39ab33c2408bb3e2c71e5426b2acb579937ef859e9005f076ea7a'],
  sml_b: [0x10890, 'f1fe09247798f0800c384e153ee6d5cb01bf6c38d5af7b7475afdf32a39f95d7'],
};
// Logo antes da trava: que peca era conferida e a chave que o U-Boot entregou ao TrustOS (a do certificado dele mesmo).
const CHAVE = '7728e30f50bfa5cea165f473175a08803f6a8346642b5aa10913e9d9e6defef6';   // num Rotate que grava normalmente
export function antesDaTrava(d) {
  const x = new TextDecoder('latin1').decode(d), f = x.lastIndexOf('uboot_vboot_verify_img() return error:param->a0=-11'), a = x.slice(Math.max(0, f - 3000), f), r = [];
  const p = [...a.matchAll(/partition_name: \w+, img_ram_addr: \w+, vbmeta_ram_addr:\w+/g)].pop(); r.push('checked: ' + (p ? p[0] : 'not found'));
  const k = [...a.matchAll(/cert_key\s*\[\d+\] ?dumpHex:32 bytes\s*\[\d+\] ?([0-9a-f]{32})\s*\[\d+\] ?([0-9a-f]{32})/g)].pop();
  r.push('key given to TrustOS: ' + (!k ? 'not found' : k[1] + k[2] === CHAVE ? 'expected' : 'different ' + k[1].slice(0, 12)));
  return r;
}
// As ultimas linhas do registro antes da trava, sem as que podem identificar o aparelho (serie, linha de comando, uid, chaves).
export function trecho(d) {
  const x = new TextDecoder('latin1').decode(d), T = 'uboot_vboot_verify_img() return error:param->a0=-11', f = x.lastIndexOf(T);
  if (f < 0) return ['crashes in log: 0'];
  const ini = x.lastIndexOf('Hit any key', f), n = x.split(T).length - 1; let fb = 0;
  for (let i = x.indexOf(T); i >= 0; i = x.indexOf(T, i + 1)) if (x.slice(Math.max(0, i - 3000, x.lastIndexOf('Booting slot', i)), i).includes('sprd_fb_secure_vboot_prepare')) fb++;
  const l = x.slice(Math.max(0, f - 9000, ini), f).split(/[\r\n\0]+/).map(v => v.replace(/[^ -~]/g, '').trim())
    .filter(v => v.length > 3 && v.length < 200 && !/serial|androidboot|cmdline|bootargs|uid|imei|\bsn\b|\bmac\b|cid|ROTATE\d|[0-9a-f]{24,}|[A-Z0-9]{12,}/i.test(v));
  return ['crashes in log: ' + n + ' | while flashing: ' + fb, '--- before the last crash ---', ...l.slice(-45)];
}
async function revisao(fdl, p) { const u = await shaHex(await fdl.le(p, UBOOT_TAM)); return p + ': ' + (UBOOT_PRONTOS.has(u) ? 'known ' : 'unknown ') + u.slice(0, 12); }
async function leSeguras(fdl) {
  const r = []; r.push(await revisao(fdl, 'uboot_b'));
  for (const [p, [n, sha]] of Object.entries(SEGURAS)) {
    const h = await shaHex((await fdl.le(p, 0x200 + n)).slice(0x200));
    r.push(p + ': ' + (h === sha ? 'official V1.44' : 'different ' + h.slice(0, 12)));
  }
  return r;
}

const SPL_TAM = 4194304, UBOOT_TAM = 3145728;

/**
 * Grava o GBDroid por fastboot a partir do zip ja aberto (Blob). plano.gravar vem de versao.js.
 * Tudo numa sessao USB so: grava todas as particoes na ordem e reinicia uma vez no fim (sem reiniciar
 * o bootloader no meio, que derrubaria a conexao da pagina). As imagens sao do lado B.
 * No lado A nao da para seguir: o set_active deste U-Boot responde OKAY e REINICIA o aparelho no modo normal (0x248e8).
 * vbmeta_b vai primeiro: o TrustOS confere a assinatura antes de gravar e, se recusar, o U-Boot reinicia (0x82c40).
 * Assim a recusa aparece em segundos, com o sistema atual ainda inteiro. As demais vbmeta sao conferidas contra ela.
 */
// Sem um lado escolhido na partida (tentativas esgotadas), o U-Boot entra em fastboot sem lado e o TrustOS cai ao conferir a
// vbmeta_b. Por isso, antes de gravar: lado B ativo com tentativas novas e nova entrada em fastboot. Quem chama reconecta e
// entra de novo com ladoPronto. Provado no Rotate em 31/12. Serve tambem para quem esta no lado A.
export async function instalaPorFastboot(fb, zip, plano, maxDownload, diz, ladoPronto = false) {
  const slot = await fb.var('current-slot');
  if (slot !== 'b' && (slot !== 'a' || ladoPronto)) throw new Error('unknown active slot: ' + slot);
  if (!ladoPronto) {
    await fb.download(registroLadoB()); await fb.flash('misc');
    await fb.rebootBootloader(); throw new Error('x_reconecta');
  }
  const raiz = p => p.particao === 'vbmeta_b';
  await gravaImagens(fb, zip, [...plano.gravar.filter(raiz), ...plano.gravar.filter(p => !raiz(p))], maxDownload, diz, plano);
  if (plano.nova) {
    await fb.erase('userdata');
    try { await fb.erase('metadata'); } catch {}
  }
  try { await ligaLadoB(fb); } catch { await fb.reboot(); }   // tudo ja foi gravado: uma falha so aqui nao vira erro
}

/**
 * Comeco da misc com o registro de lados: B ativo, com tentativas novas. Sao os mesmos valores que o set_active do U-Boot
 * escreve ao trocar de A para B (0x2495c). O set_active nao serve aqui: se o B ja e o ativo, ele nao grava nada (0x24958) e as
 * tentativas esgotadas continuam esgotadas. A misc nao passa pelo TrustOS (tabela 0x8b4f0).
 */
export function registroLadoB() {
  const d = new Uint8Array(4096), r = d.subarray(0x800, 0x820);
  r.set([0x5f, 0x62, 0, 0, 0x42, 0x43, 0x41, 0x42, 1, 2, 0, 0, 0x8e, 0, 0x6f, 0]);   // "_b", magia, versao 1, 2 lados; A: 14, sem tentativas; B: 15, 6 tentativas
  let c = ~0; for (let i = 0; i < 28; i++) { c ^= r[i]; for (let k = 0; k < 8; k++) c = c >>> 1 ^ (c & 1 ? 0xedb88320 : 0); }
  new DataView(r.buffer, r.byteOffset).setUint32(28, ~c >>> 0, true);
  return d;
}
// Devolve as tentativas de ligar ao lado B e reinicia no modo normal.
export async function ligaLadoB(fb) {
  await fb.download(registroLadoB()); await fb.flash('misc');
  await fb.reboot();
}

/**
 * Recuperacao rapida de aparelho em bootloop: pelo FDL, marca na miscdata (comando 0x2A = BSL_CMD_SET_FIRST_MODE,
 * modo 0x18 = FASTBOOT_MODE, one-shot — o U-Boot limpa a flag automaticamente ao ler) e reinicia direto em
 * fastboot (WebUSB), onde a gravacao do GBDroid leva ~70 s em vez de horas pelo FDL.
 */
export async function entraFastbootPorFdl(fdl, fdl1, fdl2) {
  await fdl.ola(); await fdl.carrega(0x5500, fdl1);
  fdl.modo(false); await fdl.ola(); await fdl.carrega(0x9EFFFE00, fdl2);
  await leLado(fdl, 'a'); await leLado(fdl, 'b');
  try {
    const log = await fdl.le('uboot_log', 4 << 20), r = leRecusas(log);
    recusas.splice(0, recusas.length, ...r);
    if (r.some(x => x.endsWith('a0=-11'))) { recusas.push(...antesDaTrava(log), ...lePistas(log)); recusas.push(...await leSeguras(fdl)); recusas.push(...trecho(log)); }
  }
  catch { try { await fdl.cmd(0x12, [], [0x80], 1000); } catch {} await new Promise(r => setTimeout(r, 500)); fdl.modo(false); }   // encerra a leitura e joga fora resposta atrasada
  await fdl.cmd(0x2a, Fdl.le32(0x18), [0x80], 10000);
  await fdl.reinicia();
}

// Particoes do plano que o U-Boot NAO manda ao TrustOS no fastboot (tabela 0x8b4f0).
// Todas as demais (vbmeta*_b, boot_b, dtbo_b, vendor_boot_b) podem ser gravadas pelo FDL para
// contornar o travamento a0=-11 do TrustOS no fastboot; em seguida o aparelho reinicia em fastboot
// para gravar apenas super, logo e fbootlogo em ~70 s.
const SO_FASTBOOT = new Set(['super', 'logo', 'fbootlogo']);

export async function gravaSemTrustOSPorFdl(fdl, fdl1, fdl2, blob, plano, diz) {
  const alvos = plano.gravar.filter(p => !SO_FASTBOOT.has(p.particao));
  const imagens = plano.imagens || {};
  const gravou = plano.gravou || new Set();
  plano.imagens = imagens; plano.gravou = gravou;
  const total = alvos.reduce((s, p) => s + p.bytes, 0);
  let prep = 0;
  for (const p of alvos) {
    if (!imagens[p.arquivo]) {
      const buf = await leImagem(blob, p.arquivo, p.bytes, n => diz('abrindo', p.arquivo, (prep + n) / total));
      diz('conferindo', p.arquivo, (prep + p.bytes) / total);
      if (await shaHex(buf) !== p.sha256) throw new Error('x_arquivo|' + p.arquivo);
      imagens[p.arquivo] = buf;
    }
    prep += p.bytes; diz('abrindo', p.arquivo, prep / total);
  }
  await fdl.ola(); await fdl.carrega(0x5500, fdl1);
  fdl.modo(false); await fdl.ola(); await fdl.carrega(0x9EFFFE00, fdl2);
  let feito = 0;
  for (const p of alvos) {
    const base = feito;
    if (!gravou.has(p.particao)) {
      diz('gravando', p.particao, base / total);
      await fdl.grava(p.particao, imagens[p.arquivo], env => diz('gravando', p.particao, (base + env) / total));
      gravou.add(p.particao);
    }
    feito += p.bytes; diz('gravando', p.particao, feito / total);
  }
  await fdl.cmd(0x2a, Fdl.le32(0x18), [0x80], 10000);
  await fdl.reinicia();
}

/**
 * So le (fdl e um SoLeitura): bootloader dos dois lados, registro do U-Boot e pecas da area segura. Devolve as linhas do
 * relatorio, sem dado pessoal, e reinicia o aparelho no modo normal. Uma leitura que falhe nao impede as outras.
 */
export async function diagnostico(fdl, fdl1, fdl2) {
  await fdl.ola(); await fdl.carrega(0x5500, fdl1);
  fdl.modo(false); await fdl.ola(); await fdl.carrega(0x9EFFFE00, fdl2);
  const r = []; let lidas = 0;
  const tenta = async (nome, f) => {
    try { r.push(...await f()); lidas++; }
    catch (e) {
      if (fdl.falha) throw e;   // o cabo caiu
      r.push(nome + ': not read (' + e.message + ')');
      try { await fdl.cmd(0x12, [], [0x80], 1000); } catch {} await new Promise(f => setTimeout(f, 500)); fdl.modo(false);
    }
  };
  for (const l of ['a', 'b']) await tenta('uboot_' + l, async () => { lados[l] = null; const v = destravado(await fdl.le('uboot_' + l, UBOOT_PONTOS)); lados[l] = [v, 'read from device']; return []; });
  let log = null;
  await tenta('uboot_a', async () => [await revisao(fdl, 'uboot_a')]);
  await tenta('secure pieces', () => leSeguras(fdl));
  await tenta('uboot_log', async () => { log = await fdl.le('uboot_log', 4 << 20); return ['--- bootloader log ---', ...leRecusas(log), ...antesDaTrava(log), ...lePistas(log), ...trecho(log)]; });
  if (!lidas) throw new Error('the Rotate did not respond');
  await fdl.reinicia();
  return r;
}

/**
 * Recuperacao de instalacao interrompida: grava o GBDroid (do zip) pelo FDL, sem stock, sem fastboot e sem
 * re-desbloquear. Para quando a gravacao por fastboot caiu no meio (tombo de USB) e o aparelho ficou em
 * bootloop. Confere cada imagem por SHA e grava no lado B; o super (sparse) e expandido para raw, que e o
 * que o FDL grava -- o mesmo caminho ja usado no voltaStock. O lado B ja esta ativo da tentativa anterior.
 */
export async function instalaPorFdl(fdl, fdl1, fdl2, blob, plano, diz) {
  await fdl.ola(); await fdl.carrega(0x5500, fdl1);
  fdl.modo(false); await fdl.ola(); await fdl.carrega(0x9EFFFE00, fdl2);
  const total = plano.reduce((s, p) => s + p.bytes, 0);
  const imagens = {}; let prep = 0;
  for (const p of plano) {                                   // abre e confere tudo antes de gravar
    const buf = await leImagem(blob, p.arquivo, p.bytes, n => diz('abrindo', p.arquivo, (prep + n) / total));
    diz('conferindo', p.arquivo, (prep + p.bytes) / total);
    if (await shaHex(buf) !== p.sha256) throw new Error('x_arquivo|' + p.arquivo);
    imagens[p.arquivo] = buf; prep += p.bytes;
  }
  let feito = 0;
  for (const p of plano) {
    const buf = imagens[p.arquivo]; const base = feito;
    diz('gravando', p.particao, base / total);
    if (ehSparse(buf)) { const { tam, blocos } = cruDeSparse(buf); await fdl.gravaFluxo(p.particao, tam, blocos, env => diz('gravando', p.particao, (base + env / tam * p.bytes) / total)); }
    else await fdl.grava(p.particao, buf);
    feito += p.bytes; diz('gravando', p.particao, feito / total);
  }
}

/**
 * Desbloqueio (aparelho de fabrica), pelo FDL: le o SPL e o U-Boot DO PROPRIO APARELHO, aplica os
 * patches ja provados e grava de volta. FDL1/FDL2 vem do firmware oficial (baixados pela pagina).
 * Guarda no PC do usuario uma copia das partes originais antes de gravar (via onCopia).
 */
export async function desbloqueia(fdl, fdl1, fdl2, onCopia, diz) {
  await fdl.ola(); await fdl.carrega(0x5500, fdl1);
  fdl.modo(false); await fdl.ola(); await fdl.carrega(0x9EFFFE00, fdl2);
  diz('desb_grava');
  const s0 = await fdl.le('splloader', SPL_TAM), u0 = await fdl.le('uboot_b', UBOOT_TAM);
  lados.b = [destravado(u0), 'read from device']; await leLado(fdl, 'a');
  const shaS = await shaHex(s0), shaU = await shaHex(u0);
  const sOk = shaS === SPL_PRONTO, uOk = UBOOT_PRONTOS.has(shaU);
  // Se o patch falha ou o resultado nao bate, o stock lido do aparelho e de outra versao (ou veio corrompido):
  // o erro leva o SHA e o tamanho do que foi lido, para o relatorio identificar a revisao sem expor dados pessoais.
  // No erro, anexa o bootloader original lido (dump) para o usuario poder salvar e nos enviar (opt-in),
  // o que permite dar suporte a essa revisao de fabrica. Sao os bytes do proprio aparelho, nada nosso.
  const info = await retrato(s0, u0);
  const erro = (tag, sha, len) => { const e = new Error(tag + '|' + sha.slice(0, 12) + '|' + len); e.dump = [['splloader', s0, shaS], ['uboot_b', u0, shaU]]; e.info = info; return e; };
  let spl, ub;
  // O que foi lido, corrigido ou nao; se nao der um resultado ja provado, tenta de novo sem as sobras depois do fim da peca (issue 7).
  const pronta = async (lido, corrige, serve) => {
    for (const d of [lido, semSobras(lido)]) {
      if (serve(await shaHex(d))) return d;
      try { const r = await corrige(d); if (serve(await shaHex(r))) return r; } catch { /* outra revisao */ }
    }
    throw 0;
  };
  try { spl = sOk ? s0 : await pronta(s0, corrigeSpl, h => h === SPL_PRONTO); }
  catch (e) { throw erro('spl', shaS, s0.length); }
  try { ub = uOk ? u0 : await pronta(u0, corrigeUboot, h => UBOOT_PRONTOS.has(h)); }
  catch (e) { throw erro('uboot', shaU, u0.length); }
  if (!sOk && onCopia) await onCopia('splloader-' + (await shaHex(s0)).slice(0, 8) + '.img', s0);
  if (!uOk && onCopia) await onCopia('uboot_b-' + (await shaHex(u0)).slice(0, 8) + '.img', u0);
  // grava e confere cada peca; grava uboot_a e uboot_b para que ambos os slots fiquem destravados
  // (evita que um aparelho no slot A ou em fallback rode o uboot_a bloqueado e trave em flash:vbmeta_b)
  const n = ['splloader', 'splloader_bak', 'uboot_a', 'uboot_b'], d = [spl, spl, ub, ub];
  for (let i = 0; i < n.length; i++) {
    if (i >= 2) lados[n[i].slice(-1)] = null;   // sendo trocado: o que foi lido antes nao vale mais
    await fdl.grava(n[i], d[i]);
    let v = await fdl.le(n[i], d[i].length);
    if (!igual(v, d[i])) { await fdl.grava(n[i], d[i]); v = await fdl.le(n[i], d[i].length); if (!igual(v, d[i])) throw new Error('write verification failed: ' + n[i]); }
    if (i >= 2) lados[n[i].slice(-1)] = ['yes', 'written by this page'];
    diz('barra', (i + 1) / n.length);
  }
  await fdl.reinicia();
}

function igual(a, b) { if (a.length !== b.length) return false; for (let i = 0; i < a.length; i++) if (a[i] !== b[i]) return false; return true; }

// FDL1/FDL2 (carregadores do modo de atualizacao), servidos ao lado da pagina (mesmo dominio: sem CORS,
// sem Google Drive). Sao extraidos do firmware oficial; a pagina confere o SHA-256 ao baixar.
export const FIRMWARE = {
  fdl1: ['fdl1.bin', 60068, '367f85f177e17b5568677f18da047e6f9bf320804591dd5e5ab32f9bee03ec43'],
  fdl2: ['fdl2.bin', 895364, '8ee9dde679aeb0e6b3cf065bcc790364aa6b2b53535124716c56a0bef777ce7c'],
};

// Baixa FDL1/FDL2 (do mesmo servidor da pagina) e confere o SHA-256. Tenta de novo em falha de rede.
export async function baixaFdl(fw = FIRMWARE) {
  const trecho = async ([arq, len, sha]) => {
    let erro;
    for (let t = 0; t < 3; t++) {
      try {
        const r = await fetch(arq, { cache: 'no-store' }); if (!r.ok) throw new Error('firmware ' + r.status);
        const b = new Uint8Array(await r.arrayBuffer());
        if (b.length !== len || await shaHex(b) !== sha) throw new Error('firmware');
        return b;
      } catch (e) { erro = e; await new Promise(f => setTimeout(f, 800 * (t + 1))); }
    }
    throw erro;
  };
  return { fdl1: await trecho(fw.fdl1), fdl2: await trecho(fw.fdl2) };
}

export { Fastboot, Fdl };

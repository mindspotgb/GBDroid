// Descobre no GitHub a ultima versao publicada: nada aqui muda de uma versao para outra.
// O navegador so consegue ler a API; os arquivos da release vem sem CORS. A lista do que gravar fica ao lado
// desta pagina (pacote-web.json) e e trocada junto com cada release; cada imagem do zip e conferida por ela.
// Se a release trouxer a lista solta (GBDroid-<versao>.json), vale a que esta dentro do zip, conferida pela soma da API.

import { leImagem } from './grava.js';
import { shaHex } from './desbloqueio.js';

const API = 'https://api.github.com/repos/mindspotgb/GBDroid/releases/latest';
const BAIXA = 'https://github.com/mindspotgb/GBDroid/releases/download/';
const OBRIGATORIAS = ['logo', 'fbootlogo', 'super', 'vbmeta_b', 'vbmeta_system_b', 'vbmeta_system_ext_b', 'vbmeta_vendor_b', 'vbmeta_product_b', 'boot_b'];
const PARTICOES = [...OBRIGATORIAS, 'vendor_boot_b', 'dtbo_b'];

/** {versao, nome, url, bytes, lista: {gravar} ou {bytes, sha256}} */
export async function ultima() {
  let r; try { r = await fetch(API, { headers: { Accept: 'application/vnd.github+json' }, cache: 'no-cache' }); } catch { throw new Error('x_consulta|'); }
  if (!r.ok) throw new Error('x_consulta|');
  const j = await r.json(), tag = String(j.tag_name || ''), versao = tag.replace(/^v/, '');
  if (!/^\d+(\.\d+)+$/.test(versao)) throw new Error('x_consulta|');
  const acha = n => (j.assets || []).find(a => a.name === n && a.state === 'uploaded');
  const nome = `GBDroid-${versao}.zip`, z = acha(nome), l = acha(`GBDroid-${versao}.json`);
  if (!z) throw new Error('x_consulta|');
  const v = { versao, nome, url: BAIXA + tag + '/' + nome, bytes: z.size };
  if (l) {
    const m = /^sha256:([0-9a-f]{64})$/.exec(l.digest || ''); if (!m || l.size > 65536) throw new Error('x_consulta|');
    v.lista = { bytes: l.size, sha256: m[1] };
  } else {
    const f = await fetch('pacote-web.json'), p = f.ok ? await f.json() : {};
    if (p.versao !== versao) throw new Error('x_consulta|');
    v.lista = { gravar: valida(p, versao) };
  }
  return v;
}

/** O que gravar, tirado do zip escolhido. Zip de outra versao, alterado ou incompleto para aqui, antes de mexer no aparelho. */
export async function plano(zip, v) {
  if (v.lista.gravar) return v.lista.gravar;
  if (zip.size !== v.bytes) throw new Error('x_arquivo|' + zip.name);
  const b = await leImagem(zip, 'pacote.json', v.lista.bytes);
  if (await shaHex(b) !== v.lista.sha256) throw new Error('x_arquivo|' + zip.name);
  return valida(JSON.parse(new TextDecoder().decode(b)), v.versao);
}

function valida(p, versao) {
  const g = p.gravar, nomes = Array.isArray(g) ? new Set(g.map(x => x.particao)) : new Set();
  const certo = p.versao === versao && p.slot === 'b' && Array.isArray(g) && nomes.size === g.length
    && OBRIGATORIAS.every(x => nomes.has(x))
    && g.every(x => PARTICOES.includes(x.particao) && x.arquivo === x.particao.replace(/_b$/, '') + '.img' && x.bytes > 0 && /^[0-9a-f]{64}$/.test(x.sha256));
  if (!certo) throw new Error('x_arquivo|pacote.json');
  return g;
}

#!/usr/bin/env node
/**
 * Confere o GET /indicadores e o GET /indicadores/atendidos do back contra o gabarito do seed grande.
 *
 *   node docs/indicadores/seed-grande/conferir_seed_grande.mjs --senha <senha> [--api http://localhost:1111] [--dia AAAA-MM-DD]
 *
 * --senha  a INDICADORES_SENHA do .env do back (ou defina a variável INDICADORES_SENHA)
 * --dia    o dia em que o seed_grande.sql rodou (D); padrão: hoje no fuso do hospital
 *
 * Sai com código 1 se algum valor não bater. Só faz leituras.
 */
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const PASTA = dirname(fileURLToPath(import.meta.url));
const gabarito = JSON.parse(readFileSync(join(PASTA, 'gabarito_seed_grande.json'), 'utf8'));

function argumento(nome) {
  const i = process.argv.indexOf(`--${nome}`);
  return i >= 0 ? process.argv[i + 1] : undefined;
}

const hojeNoHospital = () => new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Fortaleza' }).format(new Date());
const API = (argumento('api') ?? 'http://localhost:1111').replace(/\/$/, '');
const SENHA = argumento('senha') ?? process.env.INDICADORES_SENHA;
const DIA_DO_SEED = argumento('dia') ?? hojeNoHospital();

if (!SENHA) {
  console.error('Informe a senha dos indicadores: --senha <senha> (a INDICADORES_SENHA do .env do back).');
  process.exit(2);
}
if (!/^\d{4}-\d{2}-\d{2}$/.test(DIA_DO_SEED)) {
  console.error('--dia deve estar no formato AAAA-MM-DD.');
  process.exit(2);
}

function diasAntes(dia, quantos) {
  const [ano, mes, d] = dia.split('-').map(Number);
  return new Date(Date.UTC(ano, mes - 1, d - quantos)).toISOString().slice(0, 10);
}

async function buscar(caminho, periodo, escopo) {
  const params = new URLSearchParams({ ...periodo, escopo });
  let resposta;
  try {
    resposta = await fetch(`${API}${caminho}?${params}`, { headers: { 'X-Indicadores-Senha': SENHA } });
  } catch (erro) {
    throw new Error(`não foi possível conectar em ${API} (${erro.cause?.code ?? erro.message})`);
  }
  if (!resposta.ok) throw new Error(`${caminho} respondeu HTTP ${resposta.status}`);
  return resposta.json();
}

// ---- Comparação ----

const falhas = [];
let conferidos = 0;

// Tempos: o back manda minutos com fração; a tela mostra segundos inteiros. Aceita 1 s de arredondamento.
function igual(campo, esperado, obtido) {
  if (esperado === null || obtido === null || obtido === undefined) return esperado === (obtido ?? null);
  if (campo.endsWith('Minutos')) return Math.abs(Math.round(esperado * 60) - Math.round(Number(obtido) * 60)) <= 1;
  return Math.abs(Number(esperado) - Number(obtido)) < 0.001;
}

function comparar(rotulo, esperado, obtido, campo = '') {
  if (Array.isArray(esperado)) {
    // porRiscoETipo: compara pela combinação cor|tipo, não pela ordem.
    const porChave = new Map((obtido ?? []).map((item) => [`${item.risco}|${item.tipo}`, item]));
    for (const item of esperado) {
      const chave = `${item.risco}|${item.tipo}`;
      comparar(`${rotulo}[${chave}]`, item, porChave.get(chave) ?? {}, campo);
    }
    return;
  }
  if (esperado !== null && typeof esperado === 'object') {
    for (const [chave, valor] of Object.entries(esperado)) {
      if (chave === 'risco' || chave === 'tipo') continue;
      comparar(`${rotulo}.${chave}`, valor, obtido?.[chave], chave);
    }
    return;
  }
  conferidos++;
  if (!igual(campo, esperado, obtido)) falhas.push(`${rotulo}: esperado ${esperado}, veio ${obtido}`);
}

const TURNOS = { Madrugada: ['00:00', '05:59'], Manhã: ['06:00', '11:59'], Tarde: ['12:00', '17:59'], Noite: ['18:00', '23:59'] };

// Mesmo cálculo da aba "Atendidos por Horário": hora da 1ª chamada ao consultório e rechamadas do painel.
function porTurno(atendidos) {
  return Object.fromEntries(Object.entries(TURNOS).map(([turno, [inicio, fim]]) => {
    const naFaixa = atendidos.filter(({ chamadaConsultorioAt: em }) => em && em.slice(11, 16) >= inicio && em.slice(11, 16) <= fim);
    return [turno, { atendidos: naFaixa.length, rechamadas: naFaixa.reduce((s, a) => s + (a.rechamadas?.length ?? 0), 0) }];
  }));
}

// ---- Execução ----

console.log(`API ${API} · seed rodado em ${DIA_DO_SEED} (D)\n`);
const hoje = hojeNoHospital();

for (const janela of gabarito.janelas) {
  if (janela.soContagens && DIA_DO_SEED !== hoje) {
    console.log(`- ${janela.titulo}: pulado (só vale no próprio dia em que o seed rodou)`);
    continue;
  }
  const periodo = {
    inicio: `${diasAntes(DIA_DO_SEED, janela.diasAntesDeD.inicio)}T00:00:00`,
    fim: `${diasAntes(DIA_DO_SEED, janela.diasAntesDeD.fim)}T23:59:59`,
  };
  for (const escopo of ['GERAL', 'SAMU']) {
    const rotulo = `${janela.id} ${escopo}`;
    const antes = falhas.length;
    try {
      const esperado = janela[escopo];
      comparar(rotulo, esperado.indicadores, await buscar('/indicadores', periodo, escopo));
      if (esperado.atendidosPorTurno) {
        const atendidos = await buscar('/indicadores/atendidos', periodo, escopo);
        comparar(`${rotulo} atendidos`, { total: esperado.indicadores.atendidos }, { total: atendidos.length });
        comparar(`${rotulo} turnos`, esperado.atendidosPorTurno, porTurno(atendidos));
      }
    } catch (erro) {
      falhas.push(`${rotulo}: ${erro.message}`);
    }
    const ok = falhas.length === antes;
    console.log(`${ok ? '✔' : '✘'} ${janela.titulo} · ${escopo === 'GERAL' ? 'Geral' : 'SAMU'} (${periodo.inicio.slice(0, 10)} a ${periodo.fim.slice(0, 10)})`);
  }
}

console.log(`\n${conferidos} valores conferidos, ${falhas.length} diferença(s).`);
if (falhas.length) {
  console.log(falhas.map((f) => `  - ${f}`).join('\n'));
  process.exit(1);
}

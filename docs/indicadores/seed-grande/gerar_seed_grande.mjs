#!/usr/bin/env node
/**
 * Gera o seed grande dos indicadores e o gabarito dele, a partir da mesma sequência aleatória
 * (semente fixa): rodar de novo produz exatamente os mesmos arquivos.
 *
 *   node docs/indicadores/seed-grande/gerar_seed_grande.mjs
 *
 * Saída, nesta pasta:
 *   seed_grande.sql            pacientes e chamadas do painel, com datas relativas ao dia em que o SQL roda
 *   gabarito_seed_grande.md    valores esperados na tela dos indicadores
 *   gabarito_seed_grande.json  os mesmos valores, para o conferir_seed_grande.mjs comparar com o back
 *
 * As regras seguem o back: PacienteService (etapas, anonimização, rechamadas), ChamadaPainelService
 * (linhas do painel) e IndicadorRepository (fórmulas). O gabarito é calculado aqui, sem o back,
 * para servir de conferência independente. Detalhes no README.md desta pasta.
 */
import { writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const PASTA = dirname(fileURLToPath(import.meta.url));

// ---- Parâmetros ----
const SEMENTE = 20261212;
const DIAS = 30; // dias completos antes do dia em que o seed roda (D-30 a D-1)
const PACIENTES_NOS_DIAS = 3000;
const CONSULTORIOS = [1, 2, 3, 4];
// Pacientes do próprio dia D: os que estão nas filas "agora" e os já encerrados hoje.
const HOJE = { aguardandoAcolhimento: 15, aguardandoMedico: 15, encerrados: 20 };
const LINHAS_POR_INSERT = 500;

const MIN = 60;
const HORA = 60 * MIN;
const DIA = 24 * HORA;

// ---- Sorteio com semente (mulberry32) ----
function mulberry32(semente) {
  let a = semente;
  return () => {
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
const aleatorio = mulberry32(SEMENTE);
const entre = (min, max) => min + aleatorio() * (max - min);
const inteiro = (min, max) => Math.floor(entre(min, max + 1));
const chance = (p) => aleatorio() < p;
const escolher = (lista) => lista[inteiro(0, lista.length - 1)];
const ultimo = (lista) => lista[lista.length - 1];

/** Sorteia um valor de [[valor, peso], ...]. */
function sortear(opcoes) {
  let resto = aleatorio() * opcoes.reduce((soma, [, peso]) => soma + peso, 0);
  for (const [valor, peso] of opcoes) {
    resto -= peso;
    if (resto < 0) return valor;
  }
  return ultimo(opcoes)[0];
}

// ---- Regras do hospital (mesmas de schema.sql e do seed pequeno) ----
const PROTOCOLO_MINUTOS = {
  'VERMELHO|CLINICO': 0,
  'LARANJA|CLINICO': 10,
  'VERMELHO|PSIQUIATRICO': 0,
  'LARANJA|PSIQUIATRICO': 10,
  'AMARELO|PSIQUIATRICO': 60,
  'VERDE|PSIQUIATRICO': 120,
  'AZUL|PSIQUIATRICO': 240,
  'LARANJA|SAMU': 10,
};
const RISCOS = ['VERMELHO', 'LARANJA', 'AMARELO', 'VERDE', 'AZUL', 'NAO_CLASSIFICADO'];
const TIPOS_ATENDIMENTO = ['CLINICO', 'PSIQUIATRICO', 'SAMU'];
const ETAPAS_DESISTENCIA = ['AGUARDANDO_TRIAGEM', 'CHAMADO', 'AGUARDANDO_CONSULTA'];
const COMPORTAMENTOS = ['NENHUM', 'IDEACAO', 'TENTATIVA'];

// ---- Distribuições (suposições; ajuste aqui e gere de novo) ----
const TIPOS = [['PSIQUIATRICO', 60], ['CLINICO', 30], ['SAMU', 10]];
// Só cores que o protocolo aceita para cada tipo; o SAMU é sempre laranja.
const CORES = {
  CLINICO: [['VERMELHO', 25], ['LARANJA', 75]],
  PSIQUIATRICO: [['VERMELHO', 5], ['LARANJA', 15], ['AMARELO', 30], ['VERDE', 35], ['AZUL', 15]],
  SAMU: [['LARANJA', 1]],
};
// Peso das chegadas por hora do dia (0h a 23h): picos de manhã e à tarde, pouco de madrugada.
const HORAS = [1, 1, 1, 1, 1, 2, 4, 8, 10, 10, 9, 8, 6, 6, 8, 8, 8, 7, 5, 4, 4, 3, 2, 2].map((peso, hora) => [hora, peso]);
const COMPORTAMENTO = {
  PSIQUIATRICO: [['NENHUM', 70], ['IDEACAO', 22], ['TENTATIVA', 8]],
  CLINICO: [['NENHUM', 92], ['IDEACAO', 6], ['TENTATIVA', 2]],
  SAMU: [['NENHUM', 80], ['IDEACAO', 12], ['TENTATIVA', 8]],
};

// Nomes e notas só aparecem em quem ainda está nas filas: os encerrados são anonimizados como no back.
const ANONIMO = { nome: 'Paciente Anônimo', cpf: '000.000.000-00', notas: null };
const PRIMEIROS_NOMES = [
  'Ana', 'Bruno', 'Carla', 'Daniel', 'Eduarda', 'Felipe', 'Gabriela', 'Henrique', 'Isabela', 'João',
  'Karina', 'Lucas', 'Mariana', 'Nicolas', 'Otávio', 'Patrícia', 'Rafael', 'Sabrina', 'Thiago', 'Vanessa',
];
const SOBRENOMES = [
  'Almeida', 'Barbosa', 'Cardoso', 'Dias', 'Ferreira', 'Gomes', 'Lima', 'Martins',
  'Nogueira', 'Oliveira', 'Pereira', 'Ribeiro', 'Santos', 'Souza', 'Teixeira', 'Vieira',
];
const NOTAS = {
  PSIQUIATRICO: [
    'Ansiedade intensa, nega ideação suicida.',
    'Agitação psicomotora, acompanhado de familiar.',
    'Insônia há 5 dias, nega uso de substâncias.',
    'Humor deprimido e choro fácil desde ontem.',
    'Refere ideação suicida sem plano.',
    'Alucinações auditivas, parou a medicação há 2 semanas.',
  ],
  CLINICO: [
    'Dor torácica há 2 horas, PA 150x95.',
    'Febre e tosse há 3 dias.',
    'Cefaleia intensa desde a manhã.',
    'Dor abdominal e vômitos desde a madrugada.',
  ],
  SAMU: [
    'Trazido pelo SAMU após crise convulsiva.',
    'Trazido pelo SAMU com agitação intensa.',
    'Trazido pelo SAMU após queda em via pública.',
  ],
};

// ---- Fluxo de um paciente ----
// Tempos em segundos. Nos dias anteriores, a partir da meia-noite daquele dia; no dia D, a partir da chegada.

const esperaAcolhimento = () => Math.round(Math.exp(entre(Math.log(3 * MIN), Math.log(45 * MIN))));
const quantasRechamadas = () => (chance(0.1) ? (chance(0.2) ? 2 : 1) : 0);

function rechamar(chamadas, quantas) {
  for (let i = 0; i < quantas; i++) chamadas.push(ultimo(chamadas) + inteiro(2 * MIN, 4 * MIN));
}

// ~80% dentro do prazo do protocolo. No vermelho o prazo é 0 min: só a chamada no mesmo segundo fica dentro.
function esperaMedico(risco, tipo) {
  const prazo = PROTOCOLO_MINUTOS[`${risco}|${tipo}`] * MIN;
  if (prazo === 0) return chance(0.5) ? 0 : inteiro(30, 5 * MIN);
  if (chance(0.8)) return inteiro(Math.round(prazo * 0.1), prazo);
  return inteiro(prazo + 1 + Math.round(prazo * 0.05), Math.round(prazo * 2.5));
}

function novoPaciente(chegada) {
  return {
    chegada,
    status: null,
    risco: null,
    riscoTriagem: null,
    tipo: null,
    comportamento: null,
    etapa: null,
    consultorio: null,
    chamadasTriagem: [],
    classificado: null,
    chamadasConsultorio: [],
    finalizado: null,
    ...ANONIMO,
  };
}

/** Um atendimento que já terminou: finalizado pelo médico ou desistência em alguma etapa. */
function gerarEncerrado(chegada, tipoReal) {
  const p = novoPaciente(chegada);
  // Quem chega de ambulância raramente vai embora sem atendimento.
  const reducao = tipoReal === 'SAMU' ? 0.25 : 1;
  const desistir = (etapa, aPartirDe, minimo, maximo) => {
    p.status = 'DESISTENCIA';
    p.etapa = etapa;
    p.finalizado = aPartirDe + inteiro(minimo, maximo);
    return p;
  };

  if (chance(0.04 * reducao)) return desistir('AGUARDANDO_TRIAGEM', chegada, 20 * MIN, 2 * HORA);

  p.chamadasTriagem.push(chegada + esperaAcolhimento());
  // Chamado no painel e não compareceu: rechamado algumas vezes antes de desistir.
  if (chance(0.02 * reducao)) {
    rechamar(p.chamadasTriagem, inteiro(1, 3));
    return desistir('CHAMADO', ultimo(p.chamadasTriagem), 5 * MIN, 15 * MIN);
  }
  rechamar(p.chamadasTriagem, quantasRechamadas());

  // O tipo só é gravado na classificação: quem desiste antes fica sem tipo (entra no GERAL).
  p.tipo = tipoReal;
  p.risco = sortear(CORES[tipoReal]);
  p.classificado = ultimo(p.chamadasTriagem) + inteiro(3 * MIN, 10 * MIN);
  if (chance(0.04 * reducao)) return desistir('AGUARDANDO_CONSULTA', p.classificado, 15 * MIN, 3 * HORA);

  p.consultorio = escolher(CONSULTORIOS);
  p.chamadasConsultorio.push(p.classificado + esperaMedico(p.risco, p.tipo));
  if (chance(0.02 * reducao)) {
    rechamar(p.chamadasConsultorio, inteiro(1, 3));
    return desistir('CHAMADO', ultimo(p.chamadasConsultorio), 5 * MIN, 15 * MIN);
  }
  rechamar(p.chamadasConsultorio, quantasRechamadas());

  p.status = 'FINALIZADO';
  p.finalizado = ultimo(p.chamadasConsultorio) + inteiro(10 * MIN, 40 * MIN);
  p.comportamento = sortear(COMPORTAMENTO[p.tipo]);
  // Reclassificação do médico ao finalizar: "risco" vira a cor dele e a da enfermagem fica em risco_triagem.
  if (p.tipo !== 'SAMU' && chance(0.05)) {
    p.riscoTriagem = p.risco;
    p.risco = sortear(CORES[p.tipo].filter(([cor]) => cor !== p.riscoTriagem));
  }
  return p;
}

const ultimoEvento = (p) =>
  Math.max(p.chegada, ...p.chamadasTriagem, p.classificado ?? 0, ...p.chamadasConsultorio, p.finalizado ?? 0);

function identidade() {
  const nome = `${escolher(PRIMEIROS_NOMES)} ${escolher(SOBRENOMES)} ${escolher(SOBRENOMES)}`;
  // CPFs claramente fictícios; parte dos pacientes chega sem documento.
  const cpf = chance(0.3) ? '' : `000.000.${String(inteiro(100, 999))}-${String(inteiro(10, 99))}`;
  return { nome, cpf };
}

// ---- Pacientes ----

function gerarDiasAnteriores() {
  const pesos = Array.from({ length: DIAS }, () => entre(0.85, 1.15));
  const soma = pesos.reduce((a, b) => a + b, 0);
  const porDia = pesos.map((peso) => Math.round((peso / soma) * PACIENTES_NOS_DIAS));
  porDia[porDia.length - 1] += PACIENTES_NOS_DIAS - porDia.reduce((a, b) => a + b, 0);

  const pacientes = [];
  porDia.forEach((quantidade, i) => {
    const dia = DIAS - i;
    for (let n = 0; n < quantidade; n++) {
      let p;
      // Ontem termina antes da meia-noite: nenhum horário pode cair depois do momento em que o seed roda.
      do {
        p = gerarEncerrado(sortear(HORAS) * HORA + inteiro(0, HORA - 1), sortear(TIPOS));
      } while (dia === 1 && ultimoEvento(p) > DIA - MIN);
      pacientes.push({ ...p, modo: 'dia', dia });
    }
  });
  return pacientes.sort((a, b) => b.dia - a.dia || a.chegada - b.chegada);
}

// "antes": segundos entre a chegada e o momento em que o seed roda.
function gerarHoje() {
  const pacientes = [];

  for (let i = 0; i < HOJE.encerrados; i++) {
    const p = gerarEncerrado(0, sortear(TIPOS));
    const antes = Math.max(inteiro(3 * HORA, 8 * HORA), ultimoEvento(p) + inteiro(MIN, 30 * MIN));
    pacientes.push({ ...p, modo: 'agora', antes });
  }

  // Fila do médico no momento em que o seed roda: ~60% ainda dentro do prazo do protocolo.
  // O vermelho é chamado na hora, então não fica esperando na fila.
  for (let i = 0; i < HOJE.aguardandoMedico; i++) {
    const tipo = sortear(TIPOS);
    const risco = sortear(CORES[tipo].filter(([cor]) => cor !== 'VERMELHO'));
    const p = { ...novoPaciente(0), ...identidade(), status: 'AGUARDANDO_CONSULTA', tipo, risco };
    p.notas = chance(0.8) ? escolher(NOTAS[tipo]) : null;
    p.chamadasTriagem.push(esperaAcolhimento());
    rechamar(p.chamadasTriagem, quantasRechamadas());
    p.classificado = ultimo(p.chamadasTriagem) + inteiro(3 * MIN, 10 * MIN);
    const prazo = PROTOCOLO_MINUTOS[`${risco}|${tipo}`] * MIN;
    const esperando = chance(0.6) ? inteiro(MIN, Math.round(prazo * 0.8)) : inteiro(prazo + MIN, prazo * 2 + 30 * MIN);
    pacientes.push({ ...p, modo: 'agora', antes: p.classificado + esperando });
  }

  for (let i = 0; i < HOJE.aguardandoAcolhimento; i++) {
    const p = { ...novoPaciente(0), ...identidade(), status: 'AGUARDANDO_TRIAGEM' };
    pacientes.push({ ...p, modo: 'agora', antes: inteiro(MIN, 75 * MIN) });
  }

  return pacientes.sort((a, b) => b.antes - a.antes);
}

const anteriores = gerarDiasAnteriores();
const deHoje = gerarHoje();
const pacientes = [...anteriores, ...deHoje].map((p, i) => ({ ...p, id: i + 1 }));
const MAIOR_ANTES = Math.max(...deHoje.map((p) => p.antes));

// ---- SQL ----

/** Posição no tempo para pg_temp.seed_ts: segundos desde a meia-noite de D (negativo) ou antes de "agora". */
function posicao(p, t) {
  if (t === null || t === undefined) return null;
  return p.modo === 'dia' ? -p.dia * DIA + t : p.antes - t;
}

function literal(valor) {
  if (valor === null || valor === undefined) return 'NULL';
  if (typeof valor === 'number') return String(valor);
  return `'${String(valor).replace(/'/g, "''")}'`;
}

function linhasDePaciente(p) {
  return [
    p.id, p.nome, p.cpf, p.notas, p.status, p.risco, p.riscoTriagem, p.tipo, p.comportamento, p.etapa, p.consultorio,
    Math.max(0, p.chamadasTriagem.length - 1), Math.max(0, p.chamadasConsultorio.length - 1), p.modo,
    posicao(p, p.chegada), posicao(p, p.chamadasTriagem[0]), posicao(p, p.classificado),
    posicao(p, p.chamadasConsultorio[0]), posicao(p, p.finalizado),
  ];
}

// Uma linha de chamada_painel por chamada: a 1ª de cada tipo é a original, as seguintes são as rechamadas.
// A chamada guarda a cor que o paciente tinha na hora: nenhuma no acolhimento, a da enfermagem no consultório.
function chamadasDoPainel() {
  const chamadas = [];
  for (const p of pacientes) {
    for (const em of p.chamadasTriagem) {
      chamadas.push({ p, em, valores: [p.id, p.nome, 'TRIAGEM', 'Triagem', null, null, p.modo, posicao(p, em)] });
    }
    for (const em of p.chamadasConsultorio) {
      const destino = `Consultorio ${p.consultorio}`;
      chamadas.push({ p, em, valores: [p.id, p.nome, 'CONSULTORIO', destino, p.consultorio, p.riscoTriagem ?? p.risco, p.modo, posicao(p, em)] });
    }
  }
  // Em ordem de horário, para o id da chamada seguir o tempo como no sistema real (tudo de D vem depois).
  const ordem = ({ p, em }) => (p.modo === 'dia' ? -p.dia * DIA + em : DIA - (p.antes - em));
  return chamadas.sort((a, b) => ordem(a) - ordem(b)).map(({ valores }) => valores);
}

function emBlocos(linhas, montar) {
  const blocos = [];
  for (let i = 0; i < linhas.length; i += LINHAS_POR_INSERT) {
    const valores = linhas.slice(i, i + LINHAS_POR_INSERT).map((linha) => `    (${linha.map(literal).join(', ')})`);
    blocos.push(montar(valores.join(',\n')));
  }
  return blocos.join('\n\n');
}

function gerarSql() {
  const chamadas = chamadasDoPainel();
  const insertsPacientes = emBlocos(pacientes.map(linhasDePaciente), (valores) => `INSERT INTO paciente (
    id, nome, cpf, triage_notes, status, risco, risco_triagem, tipo, comportamento_suicida, etapa_desistencia,
    consultorio_id, rechamadas_triagem_count, rechamadas_consultorio_count,
    chegada_at, chamada_triagem_at, classified_at, chamada_consultorio_at, atendimento_finalizado_at)
SELECT v.id, v.nome, v.cpf, v.notas, v.status, v.risco, v.risco_triagem, v.tipo, v.comportamento, v.etapa,
       (SELECT MIN(c.id) FROM consultorio c WHERE c.numero = v.consultorio::bigint),
       v.rt::integer, v.rc::integer,
       pg_temp.seed_ts(v.modo, v.chegada::integer), pg_temp.seed_ts(v.modo, v.chamada_triagem::integer),
       pg_temp.seed_ts(v.modo, v.classificado::integer), pg_temp.seed_ts(v.modo, v.chamada_consultorio::integer),
       pg_temp.seed_ts(v.modo, v.finalizado::integer)
FROM (VALUES
${valores}
) AS v(id, nome, cpf, notas, status, risco, risco_triagem, tipo, comportamento, etapa, consultorio, rt, rc,
       modo, chegada, chamada_triagem, classificado, chamada_consultorio, finalizado);`);

  const insertsChamadas = emBlocos(chamadas, (valores) => `INSERT INTO chamada_painel (
    paciente_id, nome_paciente, tipo, destino, consultorio_id, consultorio_numero, risco, criada_em)
SELECT v.paciente_id, v.nome, v.tipo, v.destino,
       (SELECT MIN(c.id) FROM consultorio c WHERE c.numero = v.consultorio::bigint),
       v.consultorio::bigint, v.risco, pg_temp.seed_ts(v.modo, v.em::integer)
FROM (VALUES
${valores}
) AS v(paciente_id, nome, tipo, destino, consultorio, risco, modo, em);`);

  const consultorios = CONSULTORIOS.map((n) => `(${n})`).join(', ');

  return `-- =====================================================================
-- Seed GRANDE dos indicadores: ${pacientes.length} pacientes e ${chamadas.length} chamadas do painel.
--
-- ARQUIVO GERADO por gerar_seed_grande.mjs (semente ${SEMENTE}). Não edite à mão:
-- mude o gerador e rode de novo. Como usar: README.md desta pasta.
--
-- As datas são relativas ao momento em que ESTE SQL roda (fuso America/Fortaleza),
-- chamando esse dia de D:
--   * ${PACIENTES_NOS_DIAS} pacientes encerrados de D-${DIAS} a D-1 (o período do gabarito);
--   * ${deHoje.length} pacientes em D: ${HOJE.aguardandoAcolhimento} na fila do acolhimento, ${HOJE.aguardandoMedico} na fila
--     do médico e ${HOJE.encerrados} já encerrados hoje.
--
-- Precisa de um banco SEM pacientes nem chamadas (o gabarito só vale com os dados
-- daqui) e das tabelas de schema.sql. Se já houver pacientes, nada é gravado.
-- Nunca rodar no banco do hospital.
-- =====================================================================

BEGIN;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM paciente) OR EXISTS (SELECT 1 FROM chamada_painel) THEN
        RAISE EXCEPTION 'Seed grande: o banco já tem pacientes ou chamadas. Use um banco vazio (veja docs/indicadores/seed-grande/README.md).';
    END IF;
END $$;

-- Protocolo: mesmo bloco do seed pequeno (atualiza o que existe e insere o que falta).
WITH protocolo (risco, tipo, tempo_maximo_minutos) AS (
    VALUES
${Object.entries(PROTOCOLO_MINUTOS).map(([chave, minutos]) => {
    const [risco, tipo] = chave.split('|');
    return `        (${literal(risco)}, ${literal(tipo)}, ${minutos})`;
  }).join(',\n')}
),
atualizados AS (
    UPDATE protocolo_tempo pt
    SET tempo_maximo_minutos = p.tempo_maximo_minutos
    FROM protocolo p
    WHERE pt.risco = p.risco AND pt.tipo = p.tipo
    RETURNING pt.risco, pt.tipo
)
INSERT INTO protocolo_tempo (risco, tipo, tempo_maximo_minutos)
SELECT p.risco, p.tipo, p.tempo_maximo_minutos
FROM protocolo p
WHERE NOT EXISTS (SELECT 1 FROM atualizados a WHERE a.risco = p.risco AND a.tipo = p.tipo);

-- Consultórios ${CONSULTORIOS.join(', ')}: só cria os que ainda não existem.
INSERT INTO consultorio (numero)
SELECT c.numero
FROM (VALUES ${consultorios}) AS c(numero)
WHERE NOT EXISTS (SELECT 1 FROM consultorio existente WHERE existente.numero = c.numero)
ORDER BY c.numero;

-- Referência de tempo: "agora" e a meia-noite de D, no fuso do hospital.
CREATE TEMP TABLE seed_ref AS
SELECT date_trunc('second', now() AT TIME ZONE 'America/Fortaleza') AS agora,
       date_trunc('day', now() AT TIME ZONE 'America/Fortaleza') AS hoje;

-- modo 'dia':   x = segundos a partir da meia-noite de D (negativo = dias anteriores).
-- modo 'agora': x = segundos antes de agora. Se o seed rodar cedo, os horários de hoje são
--               comprimidos para caber depois da meia-noite (a ordem dos eventos não muda).
CREATE FUNCTION pg_temp.seed_ts(modo text, x integer) RETURNS timestamp LANGUAGE sql STABLE AS $f$
    SELECT CASE
               WHEN x IS NULL THEN NULL
               WHEN modo = 'dia' THEN r.hoje + make_interval(secs => x)
               ELSE r.agora - make_interval(secs => round(
                   x * LEAST(1.0, EXTRACT(EPOCH FROM (r.agora - r.hoje)) * 0.95 / ${MAIOR_ANTES})))
           END
    FROM seed_ref r
$f$;

-- ---------------------------------------------------------------------
-- Pacientes (ids explícitos, em ordem de chegada). Encerrados já anonimizados, como no back.
-- ---------------------------------------------------------------------
${insertsPacientes}

SELECT setval(pg_get_serial_sequence('paciente', 'id'), (SELECT MAX(id) FROM paciente));

-- ---------------------------------------------------------------------
-- Chamadas do painel: alimentam o painel e os "Atendidos por Horário".
-- ---------------------------------------------------------------------
${insertsChamadas}

DROP FUNCTION pg_temp.seed_ts(text, integer);
DROP TABLE seed_ref;

COMMIT;

-- Período do gabarito (gabarito_seed_grande.md) para este banco.
SELECT to_char(MIN(chegada_at), 'DD/MM/YYYY') AS gabarito_de,
       to_char((now() AT TIME ZONE 'America/Fortaleza')::date - 1, 'DD/MM/YYYY') AS gabarito_ate,
       COUNT(*) AS pacientes
FROM paciente;
`;
}

// ---- Gabarito (mesmas fórmulas do IndicadorRepository) ----

const media = (segundos) => (segundos.length ? segundos.reduce((a, b) => a + b, 0) / segundos.length / MIN : null);
const contar = (lista, condicao) => lista.filter(condicao).length;
const rechamadasDe = (p) => Math.max(0, p.chamadasTriagem.length - 1) + Math.max(0, p.chamadasConsultorio.length - 1);
const porChave = (chaves, valor) => Object.fromEntries(chaves.map((chave) => [chave, valor(chave)]));

// BigDecimal com 2 casas e HALF_UP, como IndicadorService.percentual.
const percentual = (parte, total) => (total === 0 ? 0 : Math.floor((parte * 20000 + total) / (2 * total)) / 100);

const doEscopo = (lista, escopo) => lista.filter((p) => (escopo === 'SAMU' ? p.tipo === 'SAMU' : p.tipo !== 'SAMU'));

function indicadores(lista) {
  const atendidos = lista.filter((p) => p.status === 'FINALIZADO');
  const desistentes = lista.filter((p) => p.status === 'DESISTENCIA');
  const comConsulta = lista.filter((p) => p.chamadasConsultorio.length > 0);

  const porRiscoETipo = [];
  for (const risco of RISCOS.filter((r) => r !== 'NAO_CLASSIFICADO')) {
    for (const tipo of TIPOS_ATENDIMENTO) {
      const amostra = comConsulta.filter((p) => p.risco === risco && p.tipo === tipo && p.classificado !== null);
      const esperas = amostra.map((p) => p.chamadasConsultorio[0] - p.classificado);
      const prazo = PROTOCOLO_MINUTOS[`${risco}|${tipo}`];
      const total = prazo === undefined ? 0 : amostra.length;
      const fora = prazo === undefined ? 0 : contar(esperas, (s) => s > prazo * MIN);
      porRiscoETipo.push({
        risco, tipo, tempoMedioEsperaMinutos: media(esperas), totalComProtocolo: total, foraDoPrazo: fora,
        percentualForaDoPrazo: percentual(fora, total),
      });
    }
  }

  const cadastrados = lista.length;
  const classificados = contar(lista, (p) => p.classificado !== null);
  return {
    cadastrados,
    classificados,
    atendidos: atendidos.length,
    percentualClassificados: percentual(classificados, cadastrados),
    percentualAtendidos: percentual(atendidos.length, cadastrados),
    tempoMedioAcolhimentoMinutos: media(
      lista.filter((p) => p.chamadasTriagem.length > 0).map((p) => p.chamadasTriagem[0] - p.chegada)),
    tempoMedioClassificacaoAteMedicoMinutos: media(
      comConsulta.filter((p) => p.classificado !== null).map((p) => p.chamadasConsultorio[0] - p.classificado)),
    tempoMedioEntradaAteMedicoMinutos: media(comConsulta.map((p) => p.chamadasConsultorio[0] - p.chegada)),
    contagensPorRisco: porChave(RISCOS, (r) => contar(lista, (p) => p.risco === r)),
    totalDesistencias: desistentes.length,
    desistenciasPorEtapa: porChave(ETAPAS_DESISTENCIA, (e) => contar(desistentes, (p) => p.etapa === e)),
    totalRechamadas: lista.reduce((soma, p) => soma + rechamadasDe(p), 0),
    rechamadasPorRisco: porChave(RISCOS, (r) => lista.filter((p) => p.risco === r).reduce((s, p) => s + rechamadasDe(p), 0)),
    pacientesRechamadosPorRisco: porChave(RISCOS, (r) => contar(lista, (p) => p.risco === r && rechamadasDe(p) > 0)),
    porRiscoETipo,
    comportamentoSuicida: porChave(COMPORTAMENTOS, (c) => contar(atendidos, (p) => p.comportamento === c)),
    atendidosSemAvaliacaoSuicida: contar(atendidos, (p) => p.comportamento === null),
  };
}

// Turnos da aba "Atendidos por Horário" (HourlyTab), pela hora da 1ª chamada ao consultório.
const TURNOS = [
  { label: 'Madrugada', inicio: '00:00', fim: '05:59' },
  { label: 'Manhã', inicio: '06:00', fim: '11:59' },
  { label: 'Tarde', inicio: '12:00', fim: '17:59' },
  { label: 'Noite', inicio: '18:00', fim: '23:59' },
];
function horaMinuto(segundos) {
  const doDia = ((segundos % DIA) + DIA) % DIA;
  const pad = (n) => String(n).padStart(2, '0');
  return `${pad(Math.floor(doDia / HORA))}:${pad(Math.floor((doDia % HORA) / MIN))}`;
}
function atendidosPorTurno(lista) {
  const atendidos = lista.filter((p) => p.status === 'FINALIZADO');
  return Object.fromEntries(TURNOS.map(({ label, inicio, fim }) => {
    const naFaixa = atendidos.filter((p) => {
      const hora = horaMinuto(p.chamadasConsultorio[0]);
      return hora >= inicio && hora <= fim;
    });
    return [label, { atendidos: naFaixa.length, rechamadas: naFaixa.reduce((s, p) => s + rechamadasDe(p), 0) }];
  }));
}

// Em D os horários dependem da hora em que o seed rodou: ficam só as contagens.
const CAMPOS_SO_CONTAGEM = [
  'cadastrados', 'classificados', 'atendidos', 'percentualClassificados', 'percentualAtendidos', 'contagensPorRisco',
  'totalDesistencias', 'desistenciasPorEtapa', 'totalRechamadas', 'rechamadasPorRisco', 'pacientesRechamadosPorRisco',
  'comportamentoSuicida', 'atendidosSemAvaliacaoSuicida',
];

function janela(id, titulo, inicio, fim, soContagens = false) {
  const lista = soContagens ? deHoje : anteriores.filter((p) => p.dia <= inicio && p.dia >= fim);
  const escopo = (nome) => {
    const doNome = doEscopo(lista, nome);
    const completo = indicadores(doNome);
    if (soContagens) return { indicadores: porChave(CAMPOS_SO_CONTAGEM, (c) => completo[c]) };
    return { indicadores: completo, atendidosPorTurno: atendidosPorTurno(doNome) };
  };
  return { id, titulo, diasAntesDeD: { inicio, fim }, soContagens, GERAL: escopo('GERAL'), SAMU: escopo('SAMU') };
}

const gabarito = {
  geradoPor: 'gerar_seed_grande.mjs',
  semente: SEMENTE,
  pacientes: pacientes.length,
  janelas: [
    janela('30-dias', `Últimos ${DIAS} dias (D-${DIAS} a D-1)`, DIAS, 1),
    janela('ontem', 'Ontem (D-1)', 1, 1),
    janela('hoje', 'Hoje (D), logo depois de rodar o seed', 0, 0, true),
  ],
};

// ---- Gabarito em Markdown, com os nomes da tela ----

const formatoPercentual = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 2 });
const pct = (valor) => `${formatoPercentual.format(valor)}%`;
// Igual a formatarMinutos do front: HH:MM:SS arredondado ao segundo.
function hms(minutos) {
  if (minutos === null) return '--:--:--';
  const total = Math.round(minutos * MIN);
  const pad = (n) => String(n).padStart(2, '0');
  return `${pad(Math.floor(total / HORA))}:${pad(Math.floor((total % HORA) / MIN))}:${pad(total % MIN)}`;
}
const NOMES_CORES = { VERMELHO: 'Vermelho', LARANJA: 'Laranja', AMARELO: 'Amarelo', VERDE: 'Verde', AZUL: 'Azul' };
const NOMES_TIPOS = { CLINICO: 'Clínico', PSIQUIATRICO: 'Psiquiátrico', SAMU: 'SAMU' };

function tabela(cabecalho, linhas) {
  return [`| ${cabecalho.join(' | ')} |`, `|${cabecalho.map(() => '---').join('|')}|`, ...linhas.map((l) => `| ${l.join(' | ')} |`)].join('\n');
}

function secaoMarkdown({ titulo, soContagens, GERAL, SAMU }) {
  const g = GERAL.indicadores;
  const s = SAMU.indicadores;
  const oculto = '— (oculto no SAMU)';
  const partes = [`## ${titulo}`];

  if (soContagens) {
    partes.push('Só as contagens: os horários de hoje dependem da hora em que o seed rodou. '
      + 'Valem enquanto ninguém mexer nas filas; cada ação feita nas telas muda esses números.');
  }

  partes.push('### Volumes e Fluxo', tabela(['Na tela', 'Geral', 'SAMU'], [
    ['Nº pacientes cadastrados', g.cadastrados, oculto],
    ['Nº pacientes classificados', `${g.classificados} (${pct(g.percentualClassificados)} dos cadastrados)`, s.classificados],
    ['Nº pacientes atendidos (médico)', `${g.atendidos} (${pct(g.percentualAtendidos)} dos cadastrados)`,
      `${s.atendidos} (${pct(s.percentualAtendidos)} dos cadastrados)`],
    ...Object.entries(NOMES_CORES).map(([risco, nome]) => [`Classificados por cor: ${nome}`, g.contagensPorRisco[risco], s.contagensPorRisco[risco]]),
    ['Total de desistências', g.totalDesistencias, s.totalDesistencias],
    ['Desistência: Acolhimento → Classificação', g.desistenciasPorEtapa.AGUARDANDO_TRIAGEM, oculto],
    ['Desistência: Classificação → Consulta', g.desistenciasPorEtapa.AGUARDANDO_CONSULTA, s.desistenciasPorEtapa.AGUARDANDO_CONSULTA],
    ['Desistência: Após serem chamados', g.desistenciasPorEtapa.CHAMADO, s.desistenciasPorEtapa.CHAMADO],
    ['Total de rechamadas', g.totalRechamadas, s.totalRechamadas],
    ...Object.entries(NOMES_CORES).map(([risco, nome]) => [
      `Rechamadas ${nome}`,
      `${g.rechamadasPorRisco[risco]} (${g.pacientesRechamadosPorRisco[risco]} pacientes)`,
      `${s.rechamadasPorRisco[risco]} (${s.pacientesRechamadosPorRisco[risco]} pacientes)`,
    ]),
  ]));

  partes.push('### Risco Suicida', tabela(['Na tela', 'Geral', 'SAMU'], [
    ['Tentativa de suicídio', g.comportamentoSuicida.TENTATIVA, s.comportamentoSuicida.TENTATIVA],
    ['Ideação suicida sem tentativa', g.comportamentoSuicida.IDEACAO, s.comportamentoSuicida.IDEACAO],
    ['Não relacionado a comportamento suicida', g.comportamentoSuicida.NENHUM, s.comportamentoSuicida.NENHUM],
    ['Atendidos sem avaliação', g.atendidosSemAvaliacaoSuicida, s.atendidosSemAvaliacaoSuicida],
  ]));

  if (soContagens) return partes.join('\n\n');

  partes.push('### Topo da página e Tempos de Espera', tabela(['Na tela', 'Geral', 'SAMU'], [
    ['Total de Atendimentos', g.atendidos, s.atendidos],
    ['Tempo Médio de Espera (entrada → médico)', hms(g.tempoMedioEntradaAteMedicoMinutos), hms(s.tempoMedioEntradaAteMedicoMinutos)],
    ['Espera p/ acolhimento / classificação', hms(g.tempoMedioAcolhimentoMinutos), hms(s.tempoMedioAcolhimentoMinutos)],
    ['Espera p/ 1º atendimento médico', hms(g.tempoMedioClassificacaoAteMedicoMinutos), hms(s.tempoMedioClassificacaoAteMedicoMinutos)],
    ['Espera total (NAC → médico)', hms(g.tempoMedioEntradaAteMedicoMinutos), hms(s.tempoMedioEntradaAteMedicoMinutos)],
  ]));

  const linhasNivel = (escopo, dados) => dados.porRiscoETipo
    .filter((d) => PROTOCOLO_MINUTOS[`${d.risco}|${d.tipo}`] !== undefined && (d.tipo === 'SAMU') === (escopo === 'SAMU'))
    .map((d) => [escopo === 'SAMU' ? 'SAMU' : 'Geral', `${NOMES_CORES[d.risco]} · ${NOMES_TIPOS[d.tipo]}`,
      hms(d.tempoMedioEsperaMinutos), `${pct(d.percentualForaDoPrazo)} (${d.foraDoPrazo})`, d.totalComProtocolo]);
  partes.push('### Por Nível de Emergência', tabela(['Escopo', 'Cor · tipo', 'Tempo médio', '% fora do protocolo (qtd.)', 'Total (n)'], [
    ...linhasNivel('GERAL', g), ...linhasNivel('SAMU', s),
  ]));

  partes.push('### Atendidos por Horário', 'Sem faixa: todos os atendidos do período '
    + `(Geral ${g.atendidos}, SAMU ${s.atendidos}). Por turno:`, tabela(
    ['Turno', 'Geral: atendidos na faixa', 'Geral: rechamadas', 'SAMU: atendidos na faixa', 'SAMU: rechamadas'],
    TURNOS.map(({ label }) => [label, GERAL.atendidosPorTurno[label].atendidos, GERAL.atendidosPorTurno[label].rechamadas,
      SAMU.atendidosPorTurno[label].atendidos, SAMU.atendidosPorTurno[label].rechamadas]),
  ));

  return partes.join('\n\n');
}

function gerarMarkdown() {
  return `# Gabarito do seed grande

Arquivo gerado por \`gerar_seed_grande.mjs\` (semente ${SEMENTE}) junto com o \`seed_grande.sql\`. Não edite à mão.

**D é o dia em que o \`seed_grande.sql\` rodou.** A última consulta do SQL mostra as datas do período de 30 dias.
Os valores abaixo valem para um banco que só tem os dados do seed.

- Datas no filtro de período da tela: início e fim inclusivos.
- Tempos em HH:MM:SS, como na tela. Diferença de 1 segundo é arredondamento.
- Percentuais como na tela (até 2 casas).
- "Geral" exclui o SAMU; quem desistiu antes da classificação não tem tipo e fica no Geral.

${gabarito.janelas.map(secaoMarkdown).join('\n\n')}
`;
}

writeFileSync(join(PASTA, 'seed_grande.sql'), gerarSql());
writeFileSync(join(PASTA, 'gabarito_seed_grande.json'), `${JSON.stringify(gabarito, null, 2)}\n`);
writeFileSync(join(PASTA, 'gabarito_seed_grande.md'), gerarMarkdown());

const resumo = gabarito.janelas[0];
console.log(`Gerado: ${pacientes.length} pacientes (${anteriores.length} de D-${DIAS} a D-1 e ${deHoje.length} em D).`);
console.log(`Últimos ${DIAS} dias: Geral ${resumo.GERAL.indicadores.cadastrados} cadastrados, SAMU ${resumo.SAMU.indicadores.cadastrados}.`);

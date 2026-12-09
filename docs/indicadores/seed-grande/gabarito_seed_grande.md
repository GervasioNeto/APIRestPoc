# Gabarito do seed grande

Arquivo gerado por `gerar_seed_grande.mjs` (semente 20261212) junto com o `seed_grande.sql`. Não edite à mão.

**D é o dia em que o `seed_grande.sql` rodou.** A última consulta do SQL mostra as datas do período de 30 dias.
Os valores abaixo valem para um banco que só tem os dados do seed.

- Datas no filtro de período da tela: início e fim inclusivos.
- Tempos em HH:MM:SS, como na tela. Diferença de 1 segundo é arredondamento.
- Percentuais como na tela (até 2 casas).
- "Geral" exclui o SAMU; quem desistiu antes da classificação não tem tipo e fica no Geral.

## Últimos 30 dias (D-30 a D-1)

### Volumes e Fluxo

| Na tela | Geral | SAMU |
|---|---|---|
| Nº pacientes cadastrados | 2716 | — (oculto no SAMU) |
| Nº pacientes classificados | 2546 (93,74% dos cadastrados) | 284 |
| Nº pacientes atendidos (médico) | 2389 (87,96% dos cadastrados) | 280 (98,59% dos cadastrados) |
| Classificados por cor: Vermelho | 312 | 0 |
| Classificados por cor: Laranja | 849 | 284 |
| Classificados por cor: Amarelo | 504 | 0 |
| Classificados por cor: Verde | 609 | 0 |
| Classificados por cor: Azul | 272 | 0 |
| Total de desistências | 327 | 4 |
| Desistência: Acolhimento → Classificação | 118 | — (oculto no SAMU) |
| Desistência: Classificação → Consulta | 106 | 0 |
| Desistência: Após serem chamados | 103 | 4 |
| Total de rechamadas | 802 | 71 |
| Rechamadas Vermelho | 95 (70 pacientes) | 0 (0 pacientes) |
| Rechamadas Laranja | 233 (170 pacientes) | 71 (60 pacientes) |
| Rechamadas Amarelo | 130 (99 pacientes) | 0 (0 pacientes) |
| Rechamadas Verde | 158 (113 pacientes) | 0 (0 pacientes) |
| Rechamadas Azul | 71 (54 pacientes) | 0 (0 pacientes) |

### Risco Suicida

| Na tela | Geral | SAMU |
|---|---|---|
| Tentativa de suicídio | 139 | 25 |
| Ideação suicida sem tentativa | 414 | 36 |
| Não relacionado a comportamento suicida | 1836 | 219 |
| Atendidos sem avaliação | 0 | 0 |

### Topo da página e Tempos de Espera

| Na tela | Geral | SAMU |
|---|---|---|
| Total de Atendimentos | 2389 | 280 |
| Tempo Médio de Espera (entrada → médico) | 01:18:30 | 00:30:29 |
| Espera p/ acolhimento / classificação | 00:15:02 | 00:16:00 |
| Espera p/ 1º atendimento médico | 00:56:39 | 00:07:42 |
| Espera total (NAC → médico) | 01:18:30 | 00:30:29 |

### Por Nível de Emergência

| Escopo | Cor · tipo | Tempo médio | % fora do protocolo (qtd.) | Total (n) |
|---|---|---|---|---|
| Geral | Vermelho · Clínico | 00:02:21 | 53,02% (123) | 232 |
| Geral | Vermelho · Psiquiátrico | 00:05:26 | 52,17% (36) | 69 |
| Geral | Laranja · Clínico | 00:08:02 | 19,44% (111) | 571 |
| Geral | Laranja · Psiquiátrico | 00:12:12 | 26,36% (63) | 239 |
| Geral | Amarelo · Psiquiátrico | 00:49:54 | 22,63% (110) | 486 |
| Geral | Verde · Psiquiátrico | 01:33:51 | 18,49% (108) | 584 |
| Geral | Azul · Psiquiátrico | 03:15:52 | 23,55% (61) | 259 |
| SAMU | Laranja · SAMU | 00:07:42 | 19,01% (54) | 284 |

### Atendidos por Horário

Sem faixa: todos os atendidos do período (Geral 2389, SAMU 280). Por turno:

| Turno | Geral: atendidos na faixa | Geral: rechamadas | SAMU: atendidos na faixa | SAMU: rechamadas |
|---|---|---|---|---|
| Madrugada | 183 | 36 | 17 | 7 |
| Manhã | 805 | 181 | 122 | 21 |
| Tarde | 845 | 221 | 89 | 27 |
| Noite | 556 | 135 | 52 | 11 |

## Ontem (D-1)

### Volumes e Fluxo

| Na tela | Geral | SAMU |
|---|---|---|
| Nº pacientes cadastrados | 74 | — (oculto no SAMU) |
| Nº pacientes classificados | 71 (95,95% dos cadastrados) | 13 |
| Nº pacientes atendidos (médico) | 67 (90,54% dos cadastrados) | 13 (100% dos cadastrados) |
| Classificados por cor: Vermelho | 11 | 0 |
| Classificados por cor: Laranja | 17 | 13 |
| Classificados por cor: Amarelo | 17 | 0 |
| Classificados por cor: Verde | 20 | 0 |
| Classificados por cor: Azul | 6 | 0 |
| Total de desistências | 7 | 0 |
| Desistência: Acolhimento → Classificação | 3 | — (oculto no SAMU) |
| Desistência: Classificação → Consulta | 1 | 0 |
| Desistência: Após serem chamados | 3 | 0 |
| Total de rechamadas | 30 | 4 |
| Rechamadas Vermelho | 2 (1 pacientes) | 0 (0 pacientes) |
| Rechamadas Laranja | 7 (5 pacientes) | 4 (3 pacientes) |
| Rechamadas Amarelo | 7 (5 pacientes) | 0 (0 pacientes) |
| Rechamadas Verde | 14 (9 pacientes) | 0 (0 pacientes) |
| Rechamadas Azul | 0 (0 pacientes) | 0 (0 pacientes) |

### Risco Suicida

| Na tela | Geral | SAMU |
|---|---|---|
| Tentativa de suicídio | 5 | 2 |
| Ideação suicida sem tentativa | 12 | 2 |
| Não relacionado a comportamento suicida | 50 | 9 |
| Atendidos sem avaliação | 0 | 0 |

### Topo da página e Tempos de Espera

| Na tela | Geral | SAMU |
|---|---|---|
| Total de Atendimentos | 67 | 13 |
| Tempo Médio de Espera (entrada → médico) | 01:16:33 | 00:34:27 |
| Espera p/ acolhimento / classificação | 00:13:23 | 00:17:07 |
| Espera p/ 1º atendimento médico | 00:56:21 | 00:09:25 |
| Espera total (NAC → médico) | 01:16:33 | 00:34:27 |

### Por Nível de Emergência

| Escopo | Cor · tipo | Tempo médio | % fora do protocolo (qtd.) | Total (n) |
|---|---|---|---|---|
| Geral | Vermelho · Clínico | 00:03:46 | 66,67% (6) | 9 |
| Geral | Vermelho · Psiquiátrico | 00:03:09 | 100% (2) | 2 |
| Geral | Laranja · Clínico | 00:09:38 | 33,33% (3) | 9 |
| Geral | Laranja · Psiquiátrico | 00:07:15 | 12,5% (1) | 8 |
| Geral | Amarelo · Psiquiátrico | 00:50:55 | 25% (4) | 16 |
| Geral | Verde · Psiquiátrico | 01:35:08 | 15% (3) | 20 |
| Geral | Azul · Psiquiátrico | 02:53:40 | 0% (0) | 6 |
| SAMU | Laranja · SAMU | 00:09:25 | 15,38% (2) | 13 |

### Atendidos por Horário

Sem faixa: todos os atendidos do período (Geral 67, SAMU 13). Por turno:

| Turno | Geral: atendidos na faixa | Geral: rechamadas | SAMU: atendidos na faixa | SAMU: rechamadas |
|---|---|---|---|---|
| Madrugada | 7 | 5 | 0 | 0 |
| Manhã | 20 | 2 | 4 | 0 |
| Tarde | 30 | 13 | 7 | 2 |
| Noite | 10 | 5 | 2 | 2 |

## Hoje (D), logo depois de rodar o seed

Só as contagens: os horários de hoje dependem da hora em que o seed rodou. Valem enquanto ninguém mexer nas filas; cada ação feita nas telas muda esses números.

### Volumes e Fluxo

| Na tela | Geral | SAMU |
|---|---|---|
| Nº pacientes cadastrados | 50 | — (oculto no SAMU) |
| Nº pacientes classificados | 35 (70% dos cadastrados) | 0 |
| Nº pacientes atendidos (médico) | 20 (40% dos cadastrados) | 0 (0% dos cadastrados) |
| Classificados por cor: Vermelho | 1 | 0 |
| Classificados por cor: Laranja | 20 | 0 |
| Classificados por cor: Amarelo | 2 | 0 |
| Classificados por cor: Verde | 11 | 0 |
| Classificados por cor: Azul | 1 | 0 |
| Total de desistências | 0 | 0 |
| Desistência: Acolhimento → Classificação | 0 | — (oculto no SAMU) |
| Desistência: Classificação → Consulta | 0 | 0 |
| Desistência: Após serem chamados | 0 | 0 |
| Total de rechamadas | 9 | 0 |
| Rechamadas Vermelho | 0 (0 pacientes) | 0 (0 pacientes) |
| Rechamadas Laranja | 7 (3 pacientes) | 0 (0 pacientes) |
| Rechamadas Amarelo | 0 (0 pacientes) | 0 (0 pacientes) |
| Rechamadas Verde | 2 (1 pacientes) | 0 (0 pacientes) |
| Rechamadas Azul | 0 (0 pacientes) | 0 (0 pacientes) |

### Risco Suicida

| Na tela | Geral | SAMU |
|---|---|---|
| Tentativa de suicídio | 2 | 0 |
| Ideação suicida sem tentativa | 2 | 0 |
| Não relacionado a comportamento suicida | 16 | 0 |
| Atendidos sem avaliação | 0 | 0 |

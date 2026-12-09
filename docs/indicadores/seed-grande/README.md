# Seed grande dos indicadores

Mais de 3 mil pacientes fictícios, para ver o sistema com volume de um mês de uso e conferir os indicadores
com números grandes. O seed pequeno (`../seed_teste_indicadores.sql`, 23 pacientes) continua sendo o
caso a caso dos indicadores. Este aqui testa volume e serve para a demonstração.

| Arquivo | O que é |
|---|---|
| `seed_grande.sql` | Os dados. Rode este. |
| `gabarito_seed_grande.md` | Os valores esperados em cada aba da tela de Indicadores. |
| `gabarito_seed_grande.json` | Os mesmos valores, lidos pelo conferidor. |
| `conferir_seed_grande.mjs` | Compara o back com o gabarito, indicador por indicador. |
| `gerar_seed_grande.mjs` | Gera os três primeiros arquivos. Só precisa rodar se mudar o seed. |

## O que tem no seed

As datas são relativas ao dia em que o SQL roda. Chamando esse dia de **D**:

- **3.000 pacientes já encerrados de D-30 a D-1** (cerca de 100 por dia), que formam o período do gabarito;
- **50 pacientes em D**:
  - 15 na fila do acolhimento;
  - 15 na fila do médico, alguns já com tempo excedido;
  - 20 já encerrados hoje.

As proporções são suposições, ajustáveis no gerador:

- **Tipo de atendimento:** cerca de 60% psiquiátrico, 30% clínico e 10% SAMU (sempre laranja).
- **Cores:** só as que o protocolo aceita para cada tipo.
- **Chegadas:** com picos de manhã e à tarde.
- **Desfechos:** cerca de 88% finalizados pelo médico e cerca de 11% de desistências, espalhadas pelas etapas.
- **Prazo do protocolo:** cerca de 80% dos atendidos dentro dele. No vermelho o prazo é 0 min, então só quem foi chamado no mesmo segundo fica dentro.
- **Rechamadas:** no acolhimento e no consultório.
- **Reclassificação do médico:** em 5% dos finalizados.
- **Avaliação de comportamento suicida:** em todos os finalizados.

Quem foi encerrado já está anonimizado ("Paciente Anônimo"), como o back faz. Só os 30 pacientes das
filas têm nome. Os nomes e os CPFs são fictícios.

## Como rodar

O seed só funciona num **banco sem pacientes nem chamadas**. O gabarito só vale com os dados dele, por
isso o SQL se recusa a rodar se encontrar pacientes. Use um banco separado (o exemplo usa `painel_grande`)
e **nunca** o banco do hospital.

1. **Criar o banco** `painel_grande` no mesmo Postgres. Pelo pgAdmin, ou pelo Docker:

   ```sh
   docker exec painel-postgres createdb -U postgres painel_grande
   ```

2. **Criar as tabelas** com `../schema.sql`, como no README do projeto.

3. **Rodar o seed**, que leva menos de um segundo:
   - pgAdmin: Query Tool no banco `painel_grande`, abrir `seed_grande.sql` e executar;
   - Docker:

     ```sh
     docker cp docs/indicadores/seed-grande/seed_grande.sql painel-postgres:/tmp/seed_grande.sql
     docker exec painel-postgres psql -v ON_ERROR_STOP=1 -U postgres -d painel_grande -f /tmp/seed_grande.sql
     ```

   A última consulta mostra o período do gabarito (de D-30 a D-1) e o total de pacientes (3050).

4. **Subir o back apontando para esse banco**, sem mexer no `application.properties`:

   ```sh
   # Git Bash
   SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/painel_grande ./mvnw spring-boot:run
   ```

   ```powershell
   # PowerShell
   $env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5432/painel_grande"; .\mvnw.cmd spring-boot:run
   ```

   Para voltar ao banco normal, suba sem a variável (no PowerShell, feche o terminal ou rode
   `Remove-Item Env:SPRING_DATASOURCE_URL`).

Se rodar o seed na véspera da apresentação, os 15 pacientes da fila do médico vão aparecer com muitas horas
de espera. Para a fila parecer de verdade, rode no próprio dia: apague o banco `painel_grande`, crie de novo e
repita os passos 2 e 3.

## Como conferir

**Automático**, com o back no ar:

```sh
node docs/indicadores/seed-grande/conferir_seed_grande.mjs --senha <INDICADORES_SENHA do .env>
```

O conferidor busca no `GET /indicadores` e no `GET /indicadores/atendidos`, nos escopos Geral e SAMU, os
períodos "últimos 30 dias", "ontem" e "hoje". Depois compara cada valor com o gabarito e lista as
diferenças. A conferência de "hoje" só roda no próprio dia D, e só bate enquanto ninguém mexer nas filas.

| Opção | Para quê |
|---|---|
| `--dia AAAA-MM-DD` | Conferir num dia diferente do dia em que o seed rodou. |
| `--api http://...` | Back em outro endereço. |

**Na tela**: abra os Indicadores, coloque no filtro o período que o seed mostrou (D-30 a D-1) e compare
cada aba, nos dois escopos, com `gabarito_seed_grande.md`. Depois repita com só o dia D-1 ("Ontem" no
gabarito).

O gabarito é calculado pelo gerador, sem passar pelo back, com as mesmas fórmulas de
`IndicadorRepository`. Uma diferença quer dizer que um dos dois está errado: vale abrir uma issue com o
indicador, o escopo e os dois valores.

## Mudar o seed

Ajuste os parâmetros no topo de `gerar_seed_grande.mjs` (quantidade, dias, proporções) e rode:

```sh
node docs/indicadores/seed-grande/gerar_seed_grande.mjs
```

O SQL e os dois gabaritos são gerados juntos e sempre iguais para a mesma semente. Faça commit dos
quatro arquivos juntos.

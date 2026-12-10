# APIRestPoc — Painel de Chamadas (backend)

API Spring Boot (Java 21), porta `1111`, persistência em PostgreSQL.

## Banco de dados

A aplicação conecta em `localhost:5432`, banco `painel`, usuário `postgres`.
A senha vem de `DB_PASSWORD`, lida do arquivo `.env` na raiz do projeto (fora do Git):

```sh
cp .env.example .env    # depois preencha DB_PASSWORD e INDICADORES_SENHA
```

No mesmo `.env` fica `INDICADORES_SENHA`, a senha da tela de Indicadores. O back confere essa
senha em todas as rotas `/indicadores` (cabeçalho `X-Indicadores-Senha`); ela não fica no front.
Sem ela, só os indicadores respondem 503, e o resto do sistema funciona normalmente. Detalhes em
[`docs/indicadores/endpoint.md`](docs/indicadores/endpoint.md).

### 1. Subir o Postgres

Qualquer uma das opções abaixo serve; o que importa é ter um Postgres respondendo em `localhost:5432`.

- **Instalação local (Windows):** instalar o PostgreSQL 16 (sobe como serviço do Windows) e criar o banco `painel` pelo pgAdmin.
- **Docker:**

  ```sh
  docker run -d --name painel-postgres -e POSTGRES_PASSWORD=<senha> -e POSTGRES_DB=painel -p 5432:5432 postgres:16
  ```

  A `<senha>` precisa ser a mesma do `DB_PASSWORD` no `.env`.

### 2. Criar as tabelas — `docs/indicadores/schema.sql`

Rodar **com o banco vazio, antes de subir a aplicação pela primeira vez**. O `ddl-auto=update` da
aplicação cria as tabelas sozinho no boot, e o script usa `CREATE TABLE` sem `IF NOT EXISTS`
(daria erro de "already exists"). O script também popula `protocolo_tempo` (prazos do Protocolo de
Manchester), que a aplicação não cria.

- **pgAdmin:** Query Tool no banco `painel` → abrir o arquivo → executar.
- **psql:** `psql -U postgres -d painel -f docs/indicadores/schema.sql`
  (no Windows, defina antes `PGCLIENTENCODING=UTF8` para não corromper os acentos).
- **Docker:**

  ```sh
  docker cp docs/indicadores/schema.sql painel-postgres:/tmp/schema.sql
  docker exec painel-postgres psql -U postgres -d painel -f /tmp/schema.sql
  ```

### 3. (Opcional, só em dev) Seed — `docs/indicadores/seed_teste_indicadores.sql`

Insere 23 pacientes fake para testar os indicadores. Rodar da mesma forma que o `schema.sql`, **uma vez só**
(o script não é idempotente: rodar de novo duplica os pacientes). Nunca rodar no banco do hospital.

> ⚠️ **Os dados do seed estão em 01–03/09/2026.** Filtrando por "hoje" (ou qualquer período fora
> dessa janela), o `GET /indicadores` volta tudo zerado — não é bug. Use:
>
> ```http
> GET /indicadores?inicio=2026-09-01T00:00:00&fim=2026-09-03T23:59:59
> ```
>
> Há também 1 paciente de controle em 25/08/2026, fora da janela de propósito.

Esperado nessa janela: escopo `GERAL` (padrão) 20 cadastrados / 18 classificados / 15 atendidos;
escopo `SAMU` 2 / 2 / 2. O valor esperado de cada um dos 27 indicadores, nos dois escopos, está em
[`docs/indicadores/gabarito_indicadores.pdf`](docs/indicadores/gabarito_indicadores.pdf).
Os totais em `docs/indicadores/verificar_seed_teste.sql` (22 / 20 / 17) são sem filtro de escopo.

Para testar com volume (3.050 pacientes em um mês, com as filas cheias, e um gabarito para conferir os
indicadores), use o seed grande em [`docs/indicadores/seed-grande/`](docs/indicadores/seed-grande/README.md).
Ele roda num banco separado.

## Rodando

```sh
./mvnw spring-boot:run        # Windows: mvnw.cmd spring-boot:run
```

### Fuso horário fixo: America/Fortaleza

Os horários do paciente (chegada, chamadas, classificação, finalização) e das chamadas do painel
são gravados no fuso do hospital, **America/Fortaleza**, sem depender do fuso do servidor ou do
container. O fuso fica em `Configuration/HorarioConfig` (um `Clock` usado por
`LocalDateTime.now(clock)`); não use `LocalDateTime.now()` sem ele. Assim, mesmo um servidor em UTC
(padrão de muitos containers) grava o horário de Fortaleza, e os indicadores, o filtro por horário,
o prazo da fila do médico e os cronômetros da tela não ficam 3 horas adiantados. Para conferir:

```sh
./mvnw spring-boot:run -Dspring-boot.run.jvmArguments="-Duser.timezone=UTC"
```

### Etapas do paciente

Cada ação só é aceita na etapa certa; fora dela o back responde **409** com a etapa atual na
mensagem, sem gravar nada nem chamar no painel (tela desatualizada ou clique duplo):

| Ação | Aceita quando o paciente está |
|---|---|
| `PUT /pacientes/{id}/chamar-triagem` | aguardando acolhimento, ou chamado ao acolhimento e ainda não classificado |
| `PUT /pacientes/{id}/classificar` | chamado ao acolhimento, ou aguardando consulta sem consultório (reclassificação) |
| `PUT /pacientes/{id}/chamar` | aguardando consulta sem consultório |
| `PUT /pacientes/{id}/rechamar` e `/finalizar` | chamado ao consultório |
| `PUT /pacientes/{id}/desistencia` | aguardando acolhimento, chamado (acolhimento ou consultório) ou aguardando consulta |

### Encerramento automático de pacientes parados (LGPD)

Quem vai embora sem ninguém registrar a desistência ficaria com nome e CPF no banco para sempre e
continuaria aparecendo na fila. Por isso, todo dia às **03:00** (horário de Fortaleza) a rotina
`EncerramentoAutomaticoRotina` encerra como **desistência** quem ainda está aguardando acolhimento,
chamado ou aguardando consulta com **chegada há mais de `PACIENTE_ENCERRAMENTO_HORAS`** (padrão 24,
no `.env`). Ela usa o mesmo `registrarDesistencia` da tela: anonimiza nome, CPF e notas, anonimiza as
chamadas do painel e registra a etapa da desistência. O valor das horas deve ser combinado com o
hospital; `0` desliga a rotina. O horário pode ser trocado com `PACIENTE_ENCERRAMENTO_CRON`
(formato cron do Spring). O log só traz a quantidade e os ids, nunca nome ou CPF.

## Testes

```sh
./mvnw test
```

- Os testes usam o banco `painel_test`, criado automaticamente no mesmo Postgres de `localhost:5432`.
  Nenhum teste toca no banco `painel`.
- `IndicadorRepositoryIntegrationTests` e `IndicadorServiceIntegrationTests` sobem um Postgres
  temporário via Testcontainers, então **precisam do Docker rodando**. Sem Docker, rode o resto assim:

  ```sh
  ./mvnw test '-Dtest=!IndicadorRepositoryIntegrationTests,!IndicadorServiceIntegrationTests'
  ```

### CI

Todo PR e todo push em `develop` e `main` rodam `./mvnw -B verify` (build e todos os testes) no
GitHub Actions, com um PostgreSQL 16 para o `painel_test` ([.github/workflows/ci.yml](.github/workflows/ci.yml)).

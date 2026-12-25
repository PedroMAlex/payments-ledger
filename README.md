# payments-ledger

Serviço de pagamentos com **ledger de partidas dobradas**, escrito em Java 21 e Spring Boot. Ele modela
o núcleo de uma conta digital: contas, transferências internas e externas no estilo Pix, reservas de
saldo com captura, estornos, webhooks e conciliação com o liquidante. O foco não é ter muitas
funcionalidades, e sim acertar o que dá errado em sistemas de pagamento: gasto duplo, requisição
repetida, falha no meio de uma transferência e divergência entre o que o sistema acha e o que o banco liquidou.

> Status: em construção. Acompanhe pelo [quadro do projeto](https://github.com/users/PedroMAlex/projects/3).

## O que ele faz

- **Registra todo movimento em partidas dobradas.** Cada transação contábil fecha em zero e nunca é
  alterada; um erro se corrige com um estorno.
- **Não deixa gastar duas vezes.** Contas são travadas em ordem fixa antes da checagem de saldo, e testes
  de concorrência provam que nenhum saldo de cliente fica negativo.
- **Aceita retry sem cobrar duas vezes.** Toda operação que move dinheiro exige uma `Idempotency-Key`.
- **Reserva e captura.** Um pagamento pode ser autorizado (hold), capturado total ou parcialmente, cancelado e devolvido.
- **Envia transferências para fora** por um trilho de pagamento simulado, com `endToEndId` e estados `PENDING` → `SETTLED`/`FAILED`.
- **Avisa o cliente por webhook** assinado com HMAC, entregue por um outbox transacional com retry.
- **Concilia com o liquidante.** Importa o extrato do liquidante e aponta cada divergência com o ledger.

## Como o desenho foi decidido

As decisões estão escritas antes do código e o código segue elas:

| Documento | Assunto |
|---|---|
| [Modelo de ameaças](docs/threat-model.md) | Ativos, atacantes, fronteiras e as ameaças T1–T9 |
| [Glossário](GLOSSARY.md) | Os termos de contabilidade e pagamentos usados no código |
| [ADR-0001](docs/adr/0001-double-entry-ledger.md) | Ledger de partidas dobradas com lançamentos imutáveis |
| [ADR-0002](docs/adr/0002-money-representation.md) | Representação de dinheiro |
| [ADR-0003](docs/adr/0003-concurrency-control.md) | Controle de concorrência no débito de contas |
| [ADR-0004](docs/adr/0004-idempotency-and-transactional-outbox.md) | Idempotência e outbox transacional |
| [ADR-0005](docs/adr/0005-clean-architecture-enforced-by-archunit.md) | Clean Architecture verificada pelo ArchUnit |
| [ADR-0006](docs/adr/0006-ledger-sealing-with-hmac-chain.md) | Selagem do ledger com cadeia de HMAC e âncora no log |
| [ADR-0007](docs/adr/0007-payment-lifecycle.md) | Ciclo de vida do pagamento: hold, captura, cancelamento e devolução |
| [ADR-0008](docs/adr/0008-external-transfer-and-timeout-rule.md) | Transferência externa e a regra do timeout |

A maior parte do código é escrita por agentes de IA, sempre por pull request revisado por um humano.
As regras que eles seguem estão em [`AGENTS.md`](AGENTS.md), e as regras de arquitetura são testes
que reprovam o build.

## Stack

Java 21 · Spring Boot · Maven · PostgreSQL · Flyway · ArchUnit · JUnit 5 · Testcontainers · GitHub Actions

## Roadmap

Cinco semanas, de 21/12/2026 a 24/01/2027. Cada semana é um milestone no GitHub e cada item vira um ou mais issues pequenos.

### Semana 1 — Fundação e ledger (21/12 a 27/12)

- Esqueleto do projeto: Spring Boot com Maven, pacotes da ADR-0005 com `package-info.java`.
- As sete regras da ADR-0005 como testes ArchUnit.
- `docker-compose` com PostgreSQL e Flyway para as migrações.
- GitHub Actions rodando build e testes em todo PR.
- Value object `Money` com aritmética exata (ADR-0002, T3).
- Contas e ledger: transação contábil balanceada, tabelas append-only sem `UPDATE`/`DELETE` para a role da aplicação, saldo materializado (ADR-0001, T6, T7).

### Semana 2 — Clientes e transferências internas (28/12 a 03/01)

- Clientes autenticados por API key, guardada como SHA-256 e mostrada uma vez (T4).
- Abertura de conta e consulta de saldo e extrato; conta alheia e inexistente devolvem o mesmo erro (T4).
- Transferência interna com lock ordenado e checagem de saldo depois do lock (ADR-0003, T1).
- `Idempotency-Key` obrigatória, com resposta gravada e recusa de corpo diferente (ADR-0004, T2).
- Teste de concorrência: transferências paralelas sem saldo negativo e com soma global zero.

### Semana 3 — Ciclo de vida do pagamento (04/01 a 10/01)

- Autorização com hold, captura total ou parcial e cancelamento, como máquina de estados explícita.
- Devolução total ou parcial de um pagamento capturado, como estorno no ledger.
- Transferência externa estilo Pix pelo trilho simulado: `endToEndId`, conta `settlement`, `PENDING` → `SETTLED`/`FAILED`, com devolução do valor em caso de falha.
- Tipos mascarados para documento e chave Pix (T9).

### Semana 4 — Outbox, webhooks e auditoria (11/01 a 17/01)

- Outbox transacional e publicador com `SKIP LOCKED` (ADR-0004, T6).
- Webhooks assinados com HMAC-SHA256 e timestamp, retry com backoff exponencial e estado `FAILED` (T5).
- Selagem das transações contábeis numa cadeia de HMAC, com checkpoint no log e endpoint de verificação (ADR-0006, T7).
- Teste que procura dados pessoais e segredos nos logs (T9).

### Semana 5 — Conciliação e entrega (18/01 a 24/01)

- Importação do extrato CSV do liquidante simulado e conciliação por `endToEndId` (T8).
- Relatório de divergências: faltando no extrato, sobrando no extrato, valor diferente.
- Verificações globais: soma do ledger = 0 e saldo materializado = soma dos lançamentos.
- README final com guia de execução, diagramas e demonstração; release `v1.0.0` na `main`.

### Fora do prazo

Integração real com Pix/SPI/Banco Central, cartões e adquirência, múltiplas moedas e câmbio, tarifas
e juros, antifraude, Kafka, Kubernetes, microsserviços e front-end. O trilho de pagamento fica atrás de
uma porta (`PaymentRail`), então trocar o simulado por um real toca só um adapter.

## Como rodar

Pré-requisitos: JDK 21 ou mais novo e Docker. O Maven vem pelo wrapper (`./mvnw`), não precisa instalar.

```bash
# Banco de desenvolvimento (PostgreSQL 16, só em 127.0.0.1)
docker compose up -d

# Compila e roda todos os testes, inclusive as regras de arquitetura
./mvnw verify
```

`./mvnw test` roda só os testes unitários. `./mvnw verify` roda também os de integração (`*IT`), que
sobem um PostgreSQL próprio via Testcontainers com o esquema aplicado pelo Flyway; eles precisam do Docker,
mas não do `docker compose`.

### Banco e roles

O banco tem duas roles, criadas pela primeira migração (`V1__create_database_roles.sql`):

- `ledger_migration`: dona do schema `ledger` e de tudo que as migrações criam nele. Ninguém entra com ela;
  o Flyway entra com um login de bootstrap e assume essa role antes de cada migração, a partir da V2.
  A tabela de histórico do Flyway é a exceção: ela nasce antes da V1 e fica com o login de bootstrap.
- `ledger_app`: o login da aplicação. Lê e insere, mas não cria nem altera tabelas. `UPDATE` e `DELETE`
  são concedidos tabela a tabela, e nunca nas tabelas do ledger (ADR-0001, T7).

Para subir a aplicação contra o banco do `docker compose`:

```bash
LEDGER_DB_MIGRATION_PASSWORD=ledger-dev-only LEDGER_DB_APP_PASSWORD=<escolha uma> ./mvnw spring-boot:run
```

| Variável | Para quê | Padrão |
|---|---|---|
| `LEDGER_DB_URL` | URL JDBC do banco | `jdbc:postgresql://localhost:5432/ledger` |
| `LEDGER_DB_MIGRATION_USER` | Login de bootstrap usado pelo Flyway | `ledger` |
| `LEDGER_DB_MIGRATION_PASSWORD` | Senha desse login | — |
| `LEDGER_DB_APP_PASSWORD` | Senha da role `ledger_app`, definida na V1 | — |
| `LEDGER_BOOTSTRAP_TOKEN` | Token de uso único que cria o primeiro administrador (mínimo de 32 caracteres) | — |
| `LEDGER_BOOTSTRAP_TOKEN_PATH` | Arquivo com esse token, no lugar da variável acima (nunca as duas) | — |
| `LEDGER_RAIL_SIMULATOR_ENABLED` | Liga a rota do trilho simulado (`/simulator/deposits`), que cria dinheiro sem credencial. Só para teste e demonstração | `false` |

### Primeiro administrador

O serviço nasce sem nenhuma credencial. O primeiro administrador sai de um token de bootstrap de uso
único, que o operador define em `LEDGER_BOOTSTRAP_TOKEN` ou num arquivo apontado por
`LEDGER_BOOTSTRAP_TOKEN_PATH` (não confundir com o login de bootstrap do Flyway, acima):

```bash
curl -X POST http://localhost:8080/v1/admin/bootstrap -H "Authorization: Bearer $LEDGER_BOOTSTRAP_TOKEN"
```

A resposta traz a API key do administrador (`plk_…`), **uma única vez**. Depois disso o token não funciona
mais e pode ser removido da configuração. Com a chave do administrador, cada aplicação cliente é cadastrada
em `POST /v1/admin/clients` (`{"name": "..."}`), e a resposta traz a API key dela, também uma única vez:
o banco guarda só o SHA-256 da chave.

### Autenticação e posse de conta

Toda rota, exceto o bootstrap e o health check, exige `Authorization: Bearer <api key>`. Chave ausente,
inválida ou revogada recebe o mesmo `401`, com corpo genérico. Cada conta pertence ao cliente que a abriu
em `POST /v1/accounts`, e um cliente só enxerga as próprias contas: conta de outro cliente, conta interna e
conta inexistente recebem o mesmo `404` (ameaça T4). O administrador não abre nem consulta contas (`403`).

O administrador revoga a chave de um cliente em `POST /v1/admin/clients/{id}/revoke` (`204`, e repetir é
inofensivo). A revogação vale a partir da requisição seguinte e não tem volta, nem no banco. A chave do
próprio administrador não pode ser revogada (`409`), porque o token de bootstrap não serve uma segunda vez.

### Depósito pelo trilho simulado

Dinheiro entra como um Pix recebido de outro banco. O trilho simulado tem uma rota própria, fora de `/v1`,
que faz o papel do outro banco: registra a transferência e avisa o ledger, que consulta o trilho pelo
`endToEndId` antes de lançar o débito em `settlement` e o crédito na conta. A rota cria dinheiro sem
credencial, então só existe com `LEDGER_RAIL_SIMULATOR_ENABLED=true` (padrão: desligada).

```bash
curl -X POST http://localhost:8080/simulator/deposits -H "Content-Type: application/json" \
  -d '{"endToEndId": "E12345678202612281530AbCdEfGhIjK", "accountId": "<id da conta>", "amount": 1050, "currency": "BRL"}'
```

O mesmo `endToEndId` enviado de novo credita uma vez só e devolve a mesma resposta. O mesmo `endToEndId`
com outros dados recebe `409`.

### Transferência interna

Um cliente move dinheiro de uma conta sua para qualquer conta de cliente do sistema, e a transferência
liquida na hora:

```bash
curl -X POST http://localhost:8080/v1/transfers -H "Authorization: Bearer $API_KEY" -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"sourceAccountId": "<sua conta>", "destinationAccountId": "<conta de destino>", "amount": 300, "currency": "BRL"}'
```

A resposta (`201`) traz o id da transferência, que é o id da transação contábil, e `GET /v1/transfers/{id}`
a devolve só para o dono da conta de origem. As duas contas são travadas em ordem crescente de id antes da
checagem de saldo disponível (ADR-0003). Saldo insuficiente, origem igual ao destino e destino inexistente
recebem `422`, sem nenhum lançamento. Conta de origem de outro cliente recebe o mesmo `404` de uma conta
inexistente (T4).

### Idempotency-Key

Toda rota que move dinheiro exige o header `Idempotency-Key`, de 1 a 64 caracteres, escolhido pelo
cliente (ADR-0004, T2). Sem ele, ou com mais de 64 caracteres, a resposta é `400`.

- Repetir a requisição com a mesma chave e os mesmos bytes no corpo devolve a resposta gravada, com o
  mesmo status e o mesmo `Location`, sem mover dinheiro de novo. Requisições simultâneas com a mesma chave
  esperam a primeira terminar e debitam uma vez só.
- A mesma chave com outro corpo recebe `422`. O corpo é comparado byte a byte: um retry deve reenviar
  exatamente o mesmo JSON.
- Uma requisição que falha (por exemplo, saldo insuficiente) não grava a chave, e o cliente pode repeti-la.
- Se a primeira requisição com a chave não terminar em 5 segundos, a duplicata recebe `409` e pode tentar de novo.
- A chave é de cada cliente: dois clientes podem usar o mesmo valor. Chaves com mais de 24 horas são
  removidas por um job que roda de hora em hora (propriedade `ledger.idempotency.purge-interval`, padrão
  `PT1H`); entre duas execuções, uma chave pode durar um pouco mais que 24 horas.

### Extrato da conta

O dono de uma conta lê os lançamentos dela, do mais antigo para o mais novo:

```bash
curl "http://localhost:8080/v1/accounts/<sua conta>/statement?from=2026-12-01T00:00:00Z&to=2027-01-01T00:00:00Z&limit=50" \
  -H "Authorization: Bearer $API_KEY"
```

Cada item traz data, direção (`CREDIT` ou `DEBIT`), valor em centavos, tipo e id da transação contábil, e o
saldo contábil logo depois dele. `from` (inclusivo) e `to` (exclusivo) são instantes ISO-8601 e filtram pela
data da transação. Os dois são opcionais. `limit` vai de 1 a 200, com padrão 50.

Quando há mais itens, a resposta traz `nextCursor`, que é repassado como `cursor` para pedir a página
seguinte. Os lançamentos seguem a ordem em que entraram no ledger. Como toda escrita trava a conta antes
(ADR-0003), essa ordem é estável: um lançamento novo nunca aparece no meio de páginas já lidas.

A data de cada item é o início da transação, não o commit. Por isso, em casos raros, duas datas vizinhas
saem fora de ordem, e um período que já terminou ainda pode ganhar um item, de uma transação que começou
dentro dele e só fez commit depois. O saldo depois de cada item conta todos os lançamentos anteriores da
conta, inclusive os que o período deixou de fora. Conta de outro cliente recebe o mesmo `404` de uma conta
inexistente (T4).

Um banco de desenvolvimento com contas abertas antes da autenticação não passa na migração V5, que exige
um dono para toda conta de cliente: recrie-o.

As sete regras da ADR-0005 ficam em `src/test/java/.../architecture/`. Cada regra tem um fixture que a
viola de propósito, e o teste exige que ela reprove: uma regra que não pega nada não passa.

O serviço ainda não tem lógica de negócio. O que existe a cada semana está no [roadmap](#roadmap).

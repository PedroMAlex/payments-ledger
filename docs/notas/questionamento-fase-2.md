# Questionamento da Fase 2

Registro das perguntas feitas sobre o modelo de ameaças e as ADRs, e do que cada resposta decidiu.
Nenhuma ADR é alterada aqui: quando uma resposta muda uma decisão, ela fica anotada como
**mudança pendente**, à espera de um pedido explícito para virar edição de ADR.

> Por pedido do mantenedor, cada pergunta foi fechada com a resposta recomendada.

## Q1 — Quando o estado da `Idempotency-Key` é gravado? (ADR-0004, T2)

**Problema.** A ADR-0004 não diz se o `IN_PROGRESS` é commitado antes, numa transação própria, ou junto dos
lançamentos. Commitado antes, um processo que morre no meio deixa a chave presa em `IN_PROGRESS`, e o
cliente recebe `409` para sempre. Sem cuidado com a concorrência, duas requisições simultâneas podem processar.

**Decisão.** O `INSERT` da chave, os lançamentos e a resposta ficam **numa única transação SQL**.
- Uma duplicata concorrente bloqueia no índice único `(client_id, key)` até a primeira terminar.
  Se a primeira fez commit, a duplicata recebe `unique_violation` e devolve a resposta gravada
  (ou `422`, se o corpo for diferente). Se a primeira fez rollback, a duplicata segue e processa.
- `lock_timeout` curto (5 s): se a espera estourar, a resposta é `409` e o cliente tenta de novo.
- Não existe chave presa: se o processo morre, o rollback leva a chave junto.
- Chamadas externas (trilho de pagamento) nunca acontecem dentro dessa transação; elas saem depois, pelo outbox (ver Q5).

**Mudança pendente.** ADR-0004, seção "Idempotência na entrada": remover o estado `IN_PROGRESS` commitado e descrever o fluxo acima.

## Q2 — A hash chain segura um insider com escrita no banco? (T7)

**Problema.** Com SHA-256 simples, quem escreve no banco altera uma transação e recalcula a cadeia inteira;
a verificação continua dizendo "íntegra". Além disso, calcular o elo dentro de cada escrita exige travar a
cabeça da cadeia, o que serializa **todas** as transações do sistema. E o T7 fala de insider, enquanto a seção
"fora de escopo" exclui o superusuário do banco: o texto se contradiz.

**Decisão.**
- Cada elo é um **HMAC-SHA256** com chave guardada fora do banco (variável de ambiente ou arquivo), e a cabeça
  da cadeia é **ancorada** periodicamente fora do banco (log da aplicação, com opção de arquivo).
- A cadeia é calculada **de forma assíncrona** por um job "selador", em ordem de sequência das transações já
  commitadas, fora do caminho de escrita. A escrita não espera a cadeia.
- O T7 passa a dizer: a **prevenção** vale para a role da aplicação (sem `UPDATE`/`DELETE`); contra quem tem
  outra role com escrita, a garantia é **detecção** (HMAC + âncora), não prevenção.

**Mudança pendente.** T7 e a seção 5 do `docs/threat-model.md`; ADR nova para a auditoria (chave HMAC, job selador, âncora).

## Q3 — Contas internas viram gargalo? (ADR-0001, ADR-0003)

**Problema.** Toda transferência externa credita `settlement`. Se `settlement` tem saldo materializado e é
travada com `FOR UPDATE`, todas as transferências externas do sistema passam numa fila única.

**Decisão.** Só contas que têm **checagem de saldo** (contas de cliente) têm saldo materializado e são travadas.
Contas internas (`settlement`, `fees`) não têm checagem de saldo nem linha em `account_balance`; o saldo delas é
a soma dos lançamentos, calculada sob demanda (índice por conta) e pelos jobs de verificação.

**Mudança pendente.** ADR-0001 item 5 (materialização só para contas de cliente) e ADR-0003 item 5.

## Q4 — Hold é lançamento contábil? (ADR-0001, ciclo de vida)

**Problema.** O README promete hold e captura, mas nenhuma ADR diz onde o hold fica nem como ele entra na
checagem de saldo disponível sob concorrência.

**Decisão.**
- Hold **não** é lançamento: nenhum dinheiro mudou de lugar ainda. Ele é uma linha em `hold` (valor, estado
  `ACTIVE`/`CAPTURED`/`VOIDED`/`EXPIRED`, `expires_at`).
- `account_balance` ganha a coluna `held_amount`, atualizada sob o mesmo lock da ADR-0003. Saldo disponível =
  `ledger_balance − held_amount`, sem somar holds a cada leitura.
- Captura parcial: valor capturado ≤ valor do hold; o restante é liberado na mesma transação. Uma captura por hold.
- Holds vencidos (padrão: 7 dias) são expirados por job.

**Mudança pendente.** ADR-0001 item 6; ADR nova para o ciclo de vida do pagamento (estados e transições permitidas).

## Q5 — O que acontece quando o trilho não responde? (T6, T8)

**Problema.** A transferência externa debita o cliente e chama o trilho. Se a chamada der timeout, não sabemos se
o dinheiro saiu. Marcar como `FAILED` e devolver o dinheiro pode pagar duas vezes; deixar debitado pode prender
o dinheiro do cliente.

**Decisão.**
- A API responde `202 Accepted` com estado `PENDING`. Na mesma transação: débito do cliente, crédito em
  `settlement` e um evento no outbox. O trilho é chamado depois do commit.
- **Timeout nunca é falha.** A transferência continua `PENDING` e o sistema consulta o trilho pelo `endToEndId`
  até ter uma resposta definitiva.
- `FAILED` definitivo gera um estorno (débito em `settlement`, crédito no cliente). `SETTLED` não gera lançamento novo.
- O envio é idempotente pelo `endToEndId`: reenviar a mesma ordem não cria uma segunda transferência no trilho.
- A conciliação (T8) é a última rede: uma `PENDING` antiga aparece como divergência.

**Mudança pendente.** ADR nova para a transferência externa (máquina de estados e regra do timeout); T6 cita o caso.

## Q6 — A conta de destino permite enumeração? (T4)

**Problema.** O T4 iguala "conta alheia" e "inexistente" para a conta de **origem**. Mas numa transferência interna
o destino é a conta de outro cliente, e "destino não encontrado" é um oráculo: dá para varrer ids e descobrir quais
contas existem.

**Decisão.**
- Ids de conta são UUIDs aleatórios, não sequenciais.
- Erro de destino inexistente conta para um **rate limit por cliente**; estourado, `429`.
- A confirmação de destino (como o nome mascarado no Pix) fica fora da v1.

**Mudança pendente.** T4 no `docs/threat-model.md`; rate limiting entra no roadmap da Semana 2.

## Q7 — Onde fica o segredo do webhook? (T5)

**Problema.** API keys podem ser guardadas como hash porque só precisamos comparar. O segredo do webhook não:
o sistema precisa dele em claro para assinar. Um dump do banco permite forjar webhooks.

**Decisão.** Na v1 o segredo fica no banco em claro, como **risco aceito e documentado**. Mitigações: rotação
pela API com dois segredos ativos durante a troca (o recebedor aceita os dois) e o segredo mostrado uma única vez.
Cifrar com uma chave fora do banco fica como melhoria futura.

**Mudança pendente.** Ativos e T5 no `docs/threat-model.md` (risco aceito); seção 5 (fora de escopo).

## Q8 — Existe limite de valor por operação? (ADR-0002, T3)

**Problema.** `long` aguenta até ~9,2 × 10¹⁸ centavos, mas JavaScript só representa inteiros exatos até
2⁵³ ≈ 9 × 10¹⁵. Um valor gigante pode chegar errado em clientes JS, e nenhum negócio real aceita isso.

**Decisão.** Limite configurável por operação, padrão **R$ 1.000.000,00** (100.000.000 centavos), validado na
borda e no domínio. Acima disso, `422`.

**Mudança pendente.** ADR-0002 ganha o item do limite.

## Q9 — Quando o saldo materializado é conferido? (ADR-0001, questão em aberto)

**Decisão.** Por job periódico (a cada 15 minutos e sob demanda por endpoint de admin), comparando
`account_balance` com a soma dos lançamentos de cada conta de cliente, e a soma global com zero.
Divergência é **incidente**: registra, alerta e nunca é corrigida automaticamente.

**Mudança pendente.** Fechar a questão em aberto do `docs/threat-model.md`; ADR-0001 item 5.

## Q10 — Conta de cliente pode ficar negativa? (questão em aberto)

**Decisão.** Não. A checagem de saldo disponível é obrigatória para contas de cliente, e o banco repete a regra
com `CHECK (ledger_balance - held_amount >= 0)` em `account_balance`. Contas internas podem ficar negativas
(Q3): `settlement` negativa é normal quando entra mais do que sai.

**Mudança pendente.** Fechar a questão em aberto do `docs/threat-model.md`.

## Q11 — A ordem dos webhooks é garantida? (ADR-0004)

**Problema.** Com vários publicadores usando `SKIP LOCKED` e com retries, `SETTLED` pode chegar antes de `PENDING`.

**Decisão.** Não há garantia de ordem. Cada evento leva `eventId`, `occurredAt` e a versão do recurso; o recebedor
ignora versão mais antiga que a que já tem ou consulta o estado atual na API. Documentado para os clientes.

**Mudança pendente.** ADR-0004, seção "Outbox na saída".

## Resumo das mudanças pendentes

| Documento | Mudança | Origem |
|---|---|---|
| ADR-0004 | Chave de idempotência na mesma transação dos lançamentos; sem `IN_PROGRESS` commitado; `lock_timeout` | Q1 |
| ADR-0004 | Webhooks sem garantia de ordem; versão do recurso no evento | Q11 |
| ADR-0001 | Saldo materializado só para contas de cliente; `held_amount`; job de verificação | Q3, Q4, Q9 |
| ADR-0002 | Limite por operação (R$ 1.000.000,00) | Q8 |
| ADR-0003 | Contas internas sem lock e sem checagem de saldo | Q3 |
| ADR nova | Auditoria: HMAC, job selador, âncora | Q2 |
| ADR nova | Ciclo de vida do pagamento (hold, captura, cancelamento, devolução) | Q4 |
| ADR nova | Transferência externa: estados, timeout nunca é falha, consulta por `endToEndId` | Q5 |
| Threat model | T4 (enumeração), T5 (risco aceito), T7 (detecção vs prevenção), questões em aberto fechadas | Q2, Q6, Q7, Q9, Q10 |
| README | Rate limiting na Semana 2 | Q6 |

# ADR-0004: Idempotência e outbox transacional

- Status: aceita
- Data: 2026-12
- Histórico: 2026-12-20 — revisada com o questionamento da Fase 2 (Q1 e Q11 em `docs/notas/questionamento-fase-2.md`): chave de idempotência na mesma transação dos lançamentos; webhooks sem garantia de ordem.

## Contexto

Redes falham no pior momento: o cliente envia "transfira R$ 50", o servidor processa, e a resposta
se perde. O cliente não sabe se deu certo e tenta de novo. Sem cuidado, o dinheiro sai duas vezes
(ameaça T2).

O caminho inverso tem o mesmo problema: depois de lançar uma transferência, o sistema precisa avisar
o cliente por webhook. Se o aviso for enviado dentro da transação e o commit falhar, avisamos algo que
não aconteceu; se for enviado depois do commit e o processo cair, o aviso se perde.

## Decisão

### Idempotência na entrada

1. Todo `POST` que move dinheiro exige o header `Idempotency-Key` (até 64 caracteres, gerado pelo cliente).
2. Tabela `idempotency_key` com chave única `(client_id, key)`, o hash SHA-256 do corpo da requisição
   e a resposta gravada. Não existe estado "em andamento" commitado.
3. O `INSERT` da chave, os lançamentos e a resposta ficam **numa única transação SQL**:
   - Chave nova: insere a chave, processa e grava a resposta; tudo entra no mesmo commit.
   - Duplicata **concorrente**: o `INSERT` dela bloqueia no índice único até a primeira terminar. Se a
     primeira fez commit, a duplicata recebe `unique_violation` e devolve a resposta gravada (ou `422`,
     se o corpo dela for diferente); se a
     primeira fez rollback, a duplicata segue e processa normalmente.
   - Chave repetida, mesmo corpo, já concluída: devolve a resposta gravada, sem processar de novo.
   - Chave repetida, **corpo diferente**: `422 Unprocessable Entity`.
   - `lock_timeout` de 5 segundos: se a espera no índice estourar, a resposta é `409 Conflict` e o
     cliente tenta de novo.
   - Requisição que falha (ex.: saldo insuficiente) faz rollback e leva a chave junto: nenhuma chave
     fica presa, e o cliente pode repetir a mesma chave depois (PRD #3, história 27).
   - Chamadas a sistemas externos (o trilho de pagamento) nunca acontecem dentro dessa transação; elas
     saem depois do commit, pelo outbox.
4. Chaves expiram depois de 24 horas.

### Outbox na saída

1. Cada fato que interessa a alguém de fora (transferência concluída, pagamento capturado, estorno)
   grava uma linha em `outbox_event` **na mesma transação SQL** dos lançamentos.
2. Um publicador lê eventos pendentes com `SELECT ... FOR UPDATE SKIP LOCKED`, entrega como webhook e
   marca como entregue. Falhas são repetidas com backoff exponencial, até um limite; depois disso o evento vai para `FAILED`.
3. A entrega é **pelo menos uma vez** e **sem garantia de ordem**: com vários publicadores e retries,
   `SETTLED` pode chegar antes de `PENDING`. Cada evento leva `eventId` (para deduplicar), `occurredAt`
   e a versão do recurso. O recebedor ignora um evento com versão mais antiga que a que já tem, ou
   consulta o estado atual na API.
4. O webhook é assinado com HMAC-SHA256 sobre `timestamp + "." + corpo`, com segredo por cliente,
   e leva o timestamp no header; o recebedor rejeita timestamps fora de uma janela de 5 minutos (ameaça T5).

## Consequências

- ✅ Retry do cliente é seguro: no máximo um débito por chave.
- ✅ Nenhum webhook de algo que não foi gravado; nenhum fato gravado sem webhook eventual.
- ✅ Sem broker de mensagens: o PostgreSQL já resolve nesta escala.
- ✅ Nenhuma chave de idempotência fica presa se o processo cair no meio: o rollback leva a chave junto.
- ⚠️ Uma duplicata concorrente segura uma conexão enquanto espera no índice único (até o `lock_timeout`).
- ⚠️ O cliente pode receber o mesmo webhook mais de uma vez, ou fora de ordem, e precisa deduplicar pelo
  `eventId` e comparar a versão do recurso.
- ⚠️ Atraso de entrega igual ao intervalo de polling do publicador.

## Alternativas consideradas

- **Deduplicação só por regra de negócio** (ex.: "mesmo valor e destino em 1 minuto") — rejeitada:
  bloqueia transferências legítimas repetidas e não cobre todos os casos.
- **Kafka ou RabbitMQ com publicação direta** — rejeitada: escrever no banco e no broker sem
  coordenação é justamente o problema que o outbox resolve; e o broker está fora do escopo.
- **Change Data Capture (Debezium)** — solução de produção comum para o outbox, mas pesada para este projeto.

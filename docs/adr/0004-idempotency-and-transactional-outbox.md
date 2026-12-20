# ADR-0004: Idempotência e outbox transacional

- Status: aceita
- Data: 2026-12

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
2. Tabela `idempotency_key` com chave única `(client_id, key)`, o hash SHA-256 do corpo da requisição,
   o estado (`IN_PROGRESS`, `COMPLETED`) e a resposta gravada.
3. Comportamento:
   - Chave nova: grava `IN_PROGRESS` e processa; ao fim, grava a resposta na **mesma transação** dos lançamentos.
   - Chave repetida, mesmo corpo, concluída: devolve a resposta gravada, sem processar de novo.
   - Chave repetida, mesmo corpo, em andamento: `409 Conflict`.
   - Chave repetida, **corpo diferente**: `422 Unprocessable Entity`.
4. Chaves expiram depois de 24 horas.

### Outbox na saída

1. Cada fato que interessa a alguém de fora (transferência concluída, pagamento capturado, estorno)
   grava uma linha em `outbox_event` **na mesma transação SQL** dos lançamentos.
2. Um publicador lê eventos pendentes com `SELECT ... FOR UPDATE SKIP LOCKED`, entrega como webhook e
   marca como entregue. Falhas são repetidas com backoff exponencial, até um limite; depois disso o evento vai para `FAILED`.
3. A entrega é **pelo menos uma vez**. Cada evento tem um id único que o recebedor usa para deduplicar.
4. O webhook é assinado com HMAC-SHA256 sobre `timestamp + "." + corpo`, com segredo por cliente,
   e leva o timestamp no header; o recebedor rejeita timestamps fora de uma janela de 5 minutos (ameaça T5).

## Consequências

- ✅ Retry do cliente é seguro: no máximo um débito por chave.
- ✅ Nenhum webhook de algo que não foi gravado; nenhum fato gravado sem webhook eventual.
- ✅ Sem broker de mensagens: o PostgreSQL já resolve nesta escala.
- ⚠️ O cliente pode receber o mesmo webhook mais de uma vez e precisa deduplicar pelo id do evento.
- ⚠️ Atraso de entrega igual ao intervalo de polling do publicador.

## Alternativas consideradas

- **Deduplicação só por regra de negócio** (ex.: "mesmo valor e destino em 1 minuto") — rejeitada:
  bloqueia transferências legítimas repetidas e não cobre todos os casos.
- **Kafka ou RabbitMQ com publicação direta** — rejeitada: escrever no banco e no broker sem
  coordenação é justamente o problema que o outbox resolve; e o broker está fora do escopo.
- **Change Data Capture (Debezium)** — solução de produção comum para o outbox, mas pesada para este projeto.

# ADR-0008: Transferência externa e a regra do timeout

- Status: aceita
- Data: 2026-12
- Histórico: 2026-12-20 — criada a partir do questionamento da Fase 2 (Q5 em `docs/notas/questionamento-fase-2.md`).

## Contexto

Uma transferência externa, no estilo Pix, manda dinheiro para outra instituição por um **trilho de
pagamento** que o sistema não controla (no Brasil, o SPI do Banco Central; aqui, um trilho simulado).
O trilho pode confirmar, recusar, demorar ou simplesmente não responder.

O caso perigoso é o **timeout**: quando a chamada não volta, o dinheiro pode ter saído ou não. Tratar
timeout como recusa e estornar o valor ao cliente paga duas vezes se o trilho tinha liquidado. E chamar
o trilho de dentro da transação SQL deixa dinheiro fora do ledger se o commit falhar depois do envio,
além de segurar locks enquanto o trilho demora.

## Decisão

### 1. Estados e lançamentos

```mermaid
stateDiagram-v2
    [*] --> PENDING: criar
    PENDING --> SETTLED: trilho confirma
    PENDING --> FAILED: trilho recusa
```

| Estado | Lançamentos |
|---|---|
| `PENDING` (criação) | débito no cliente, crédito em `settlement` |
| `SETTLED` | nenhum: o dinheiro já tinha saído do cliente |
| `FAILED` | estorno da transação de criação: débito em `settlement`, crédito no cliente |

`SETTLED` e `FAILED` são finais. O dinheiro sai da conta do cliente **já na criação**, como no Pix, e
`settlement` guarda o valor em trânsito. Pela convenção do ledger, transferências que saem deixam
`settlement` positiva, e depósitos que entram a deixam negativa (ADR-0003).

### 2. Criação

`POST /v1/external-transfers`, feito pelo cliente dono da conta de origem, com `Idempotency-Key`.
A ordem dos passos importa:

1. **Idempotência primeiro.** Se a chave já tem resposta gravada, devolve essa resposta e para aqui
   (ADR-0004). Assim, repetir um pedido já concluído nunca depende do diretório de chaves Pix.
2. **Resolução da chave Pix**, fora de qualquer transação SQL, no diretório do trilho. Chave
   desconhecida responde `422` e conta para o rate limit de destino inexistente (Q6), para não virar um
   oráculo de chaves.
3. **Uma transação SQL:** grava a chave de idempotência, trava a conta do cliente (ADR-0003), confere o
   saldo disponível, gera o `endToEndId`, grava a transferência em `PENDING` **com o destino resolvido**
   (instituição e conta), os lançamentos e dois registros no outbox: o comando de envio ao trilho e o
   evento `external_transfer.created` para o webhook do cliente.
4. Responde **`202 Accepted`** com o estado `PENDING` e o `endToEndId`.

O `endToEndId` segue o formato do Pix: `E` + identificador da instituição (8 dígitos) + data e hora em
UTC (`yyyyMMddHHmm`) + 11 caracteres alfanuméricos aleatórios, 32 no total, com índice único.

### 3. Envio ao trilho, sem transação aberta

O publicador da ADR-0004 trava o evento com `FOR UPDATE SKIP LOCKED` e só marca a entrega no fim. Para
o trilho, isso deixaria uma transação aberta durante a chamada externa. O envio segue outro padrão,
com **três passos curtos**:

1. Numa transação curta, reserva o comando de envio (estado `IN_FLIGHT`, com prazo de 30 segundos) e faz commit.
2. Chama o trilho **fora de qualquer transação**, usando o destino gravado na criação, nunca uma nova
   resolução da chave (a chave pode ter mudado de banco nesse meio-tempo).
3. Numa nova transação curta, registra o resultado (seção 5). Se o processo cair entre os passos, o prazo
   do `IN_FLIGHT` vence e outro publicador reenvia.

O envio é idempotente pelo `endToEndId`. Isso torna o reenvio seguro **desde que** as respostas sejam
lidas como na seção 4.

### 4. Como ler as respostas do trilho

| Resposta | O que significa | O que o sistema faz |
|---|---|---|
| Liquidada | o dinheiro chegou | `SETTLED` |
| Recusada, com motivo de negócio (conta de destino inválida, limite, bloqueio) | o dinheiro não saiu | `FAILED` com estorno |
| **Recusada por `endToEndId` duplicado** | a ordem **já existe** no trilho | **não é recusa**: consulta o estado dessa ordem |
| Em processamento | ainda não há resposta | continua `PENDING` |
| Timeout | não se sabe | continua `PENDING` |
| Ordem não encontrada | o envio pode não ter chegado, ou ainda está em trânsito | ver abaixo |

**Ordem não encontrada:** o sistema só reenvia dentro de uma **janela de reenvio** de 10 minutos a partir
da criação. Depois dela, nunca mais reenvia: um reenvio dias depois executaria um pagamento que o cliente
já deu como perdido. A transferência continua `PENDING`, com alerta.

**Timeout nunca é recusa.** Um job consulta o trilho pelo `endToEndId` das transferências `PENDING`, com
backoff exponencial configurável (teto de 10 minutos entre consultas), e nunca desiste por tempo: só uma
resposta da tabela acima muda o estado.

### 5. Aplicando uma resposta

- Cada resposta é aplicada numa transação própria, **uma transferência por transação**, inclusive no job
  de consulta.
- Ordem de locks: lê a conta do cliente da transferência sem lock (ela nunca muda), trava a conta
  (ADR-0003), depois trava a linha da transferência, e só então relê o estado. O controle do envio
  (tentativas, `IN_FLIGHT`) fica só na linha do outbox e nunca segura a transferência nem a conta.
- Resposta que confirma o estado atual (um `SETTLED` repetido) é ignorada.
- Cada mudança de estado grava no outbox o evento `external_transfer.settled` ou
  `external_transfer.failed`, com a `version` da transferência, que sobe a cada mudança (ADR-0004).

### 6. O que a v1 não resolve sozinha

- **Resposta que contradiz um estado final** (um `SETTLED` depois de `FAILED`, por exemplo) é registrada
  como incidente e **não gera lançamento**. Corrigir exigiria debitar o cliente de novo, e nem o admin
  movimenta dinheiro de cliente (PRD, história 60). Um fluxo de correção assistida fica fora da v1.
- **`PENDING` sem resposta há mais de 24 horas** gera alerta e continua `PENDING`. O dinheiro do cliente
  fica em trânsito até uma resposta do trilho; liberar por tempo arriscaria pagar duas vezes.
- **A conciliação é a última rede** (T8): ela casa cada transferência externa com o extrato do
  liquidante pelo `endToEndId`. Uma `PENDING` que o liquidante não conhece aparece como "faltando no
  extrato". Comparar também o estado (`PENDING` aqui, liquidada lá) é uma melhoria candidata para o #36.

### 7. Relação com outras decisões

- **ADR-0004:** o publicador de comandos para o trilho usa o padrão da seção 3, não o de webhooks.
  Usar o mesmo padrão para webhooks fica como melhoria; até lá, a ADR-0004 vale para eles.
- **Ordem de locks:** contas antes da linha da transferência, a mesma regra que a ADR-0007 (em revisão
  no PR #42) define para pagamentos.

## Consequências

- ✅ Nenhum caminho estorna dinheiro que pode já ter saído: o estorno só acontece com recusa de negócio explícita.
- ✅ Nenhuma transação SQL fica aberta esperando o trilho; os locks duram milissegundos.
- ✅ Queda do processo em qualquer ponto é recuperável: o comando reenvia dentro da janela, e o envio é idempotente.
- ⚠️ O cliente pode ver uma transferência `PENDING` por muito tempo se o trilho sumir. Aceito: é melhor
  que um saldo errado. O alerta de 24 horas e a conciliação garantem que alguém olhe.
- ⚠️ Contradições do trilho e `PENDING` antigas viram trabalho manual sem ferramenta na v1.

## Alternativas consideradas

- **Chamar o trilho dentro da requisição e responder `201` com o resultado** — rejeitada pelos motivos do Contexto.
- **Timeout vira `FAILED` com estorno** — rejeitada: paga duas vezes quando o trilho tinha liquidado.
- **Resolver `PENDING` antiga por tempo** — rejeitada pelo mesmo motivo: tempo não é resposta.
- **Reservar com hold e só debitar no `SETTLED`** — mais parecido com o cartão (ADR-0007), mas o Pix
  debita na hora, e o saldo contábil do cliente ficaria diferente do que já saiu de fato.
- **Reenviar sempre que a ordem não for encontrada** — rejeitada: sem janela, executaria pagamentos
  muito tempo depois de o cliente desistir deles.

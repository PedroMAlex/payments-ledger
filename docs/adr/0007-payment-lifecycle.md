# ADR-0007: Ciclo de vida do pagamento (hold, captura, cancelamento, devolução)

- Status: aceita
- Data: 2026-12
- Histórico: 2026-12-20 — criada a partir do questionamento da Fase 2 (Q4 em `docs/notas/questionamento-fase-2.md`).

## Contexto

Uma transferência interna liquida na hora. Um **pagamento** não: como numa compra com cartão, o pagador
**autoriza** um valor (que fica reservado no saldo dele, o hold) e o recebedor depois **captura** esse
valor, total ou parcialmente. Antes da captura, a autorização pode ser **cancelada** ou **expirar**.
Depois da captura, o recebedor pode **devolver** parte ou todo o valor.

Sem regras fixas, cada uma dessas operações vira um caso especial no código, e as combinações erradas
aparecem em produção: capturar duas vezes, devolver mais do que foi capturado, um hold que nunca é
liberado, uma captura e uma expiração simultâneas liberando o mesmo hold duas vezes, ou o pagador
tirando dinheiro de volta da conta do recebedor sem o consentimento dele.

## Decisão

### 1. Estados e transições

```mermaid
stateDiagram-v2
    [*] --> AUTHORIZED: autorizar
    AUTHORIZED --> CAPTURED: capturar
    AUTHORIZED --> VOIDED: cancelar
    AUTHORIZED --> EXPIRED: expirar
    CAPTURED --> PARTIALLY_REFUNDED: devolver
    CAPTURED --> REFUNDED: devolver
    PARTIALLY_REFUNDED --> PARTIALLY_REFUNDED: devolver
    PARTIALLY_REFUNDED --> REFUNDED: devolver
```

| De | Operação | Para |
|---|---|---|
| (novo) | autorizar | `AUTHORIZED` |
| `AUTHORIZED` | capturar | `CAPTURED` |
| `AUTHORIZED` | cancelar | `VOIDED` |
| `AUTHORIZED` | expirar (só o job) | `EXPIRED` |
| `CAPTURED` ou `PARTIALLY_REFUNDED` | devolver | `REFUNDED` se o total devolvido alcançar o capturado; senão `PARTIALLY_REFUNDED` |

A tabela é a fonte da verdade; o diagrama só a desenha. `VOIDED`, `EXPIRED` e `REFUNDED` são finais.
Qualquer operação fora da tabela responde **`409 Conflict`** com o estado atual do pagamento no corpo e
**nenhum efeito**.

### 2. O pagamento

- Tem pagador e recebedor, ambos **contas de cliente**, diferentes entre si e na mesma moeda (só BRL na v1).
  Pagador e recebedor nunca mudam depois da autorização.
- Guarda `authorized_amount`, `captured_amount` e `refunded_amount`, todos na moeda do pagamento, com
  `captured_amount ≤ authorized_amount` e `refunded_amount ≤ captured_amount`, repetidos como `CHECK` no banco.
- Guarda `expires_at`: autorização + 7 dias.
- Tem uma `version`, que começa em 1 e sobe a cada operação. É a "versão do recurso" que os eventos de
  webhook carregam (ADR-0004).
- Toda operação exige `Idempotency-Key` (ADR-0004).

### 3. Quem pode fazer cada operação

A regra é **quem é debitado decide**:

| Operação | Quem pode | Por quê |
|---|---|---|
| Autorizar | o cliente dono da conta do **pagador** | é o consentimento do pagador para ser debitado até o valor autorizado |
| Capturar | o cliente dono da conta do **recebedor** | executa um débito que o pagador já consentiu, nunca acima dele |
| Cancelar | o cliente dono da conta do **recebedor** | o recebedor libera uma reserva feita a favor dele |
| Devolver | o cliente dono da conta do **recebedor** | a devolução debita o recebedor; só ele consente com isso |

Para qualquer outro cliente, o pagamento não existe: a resposta é o mesmo `404` de um pagamento
inexistente (T4). Quando pagador e recebedor pertencem ao mesmo cliente, ele pode fazer todas as operações.

### 4. Como cada operação aparece no ledger

| Operação | Lançamentos | `held_amount` do pagador |
|---|---|---|
| Autorizar `a` | nenhum | `+ a` (`422` se o saldo disponível não cobre) |
| Capturar `x`, com `0 < x ≤ a` | débito no pagador e crédito no recebedor, valor `x` | `− a` (o hold inteiro é liberado) |
| Cancelar | nenhum | `− a` |
| Expirar | nenhum | `− a` |
| Devolver `y` | débito no recebedor e crédito no pagador, valor `y`, numa transação de devolução que referencia a transação da captura | sem mudança |

- **Hold não é lançamento** (ADR-0001, Q4): na autorização nenhum dinheiro mudou de lugar.
- **Captura única.** `x` acima do autorizado, zero ou negativo responde `422`. Capturar menos que o
  autorizado libera o restante na mesma transação; não existe segunda captura.
- **Devolução** exige `refunded_amount + y ≤ captured_amount` e saldo disponível do recebedor ≥ `y`;
  senão `422`. Uma devolução parcial **não** é um estorno (que, pelo glossário, anula a transação
  inteira): é uma transação própria, do tipo devolução, que aponta para a captura.
- Em toda operação, `ledger_balance − held_amount ≥ 0` continua valendo para pagador e recebedor
  (ADR-0001): a captura deixa o disponível do pagador maior ou igual ao de antes, e a devolução só passa
  se o recebedor tiver saldo disponível.

### 5. Concorrência

Toda operação segue estes passos, nesta ordem:

1. lê pagador e recebedor do pagamento **sem lock** (eles nunca mudam);
2. trava as contas de cliente envolvidas, em ordem crescente de id (ADR-0003);
3. trava a linha do pagamento (`SELECT … FOR UPDATE`);
4. relê o estado do pagamento e só então decide.

Assim, uma captura e uma expiração simultâneas nunca liberam o mesmo hold duas vezes: a segunda a obter
o lock encontra o estado já mudado. Esta ordem (contas antes do pagamento) passa a fazer parte da ordem
de locks do projeto.

### 6. Expiração

- Um job a cada minuto expira os pagamentos `AUTHORIZED` com `expires_at` vencido. **Cada pagamento é
  expirado na sua própria transação**, seguindo os passos da seção 5. Expirar vários numa transação só
  travaria contas de pagamentos diferentes fora de ordem e poderia criar deadlock com uma transferência.
- **Captura depois do vencimento**, antes de o job passar: a captura confere `expires_at` depois do
  lock. Se venceu, responde `409`, sem efeito (o estado ainda é `AUTHORIZED`; o corpo traz o `expires_at`
  vencido). Como a requisição falhou, a `Idempotency-Key` não fica gravada (ADR-0004). O job expira o
  pagamento e libera o hold em até um minuto.

### 7. Eventos

Cada operação grava no outbox, na mesma transação (ADR-0004), um evento `payment.authorized`,
`payment.captured`, `payment.voided`, `payment.expired` ou `payment.refunded`, com a `version` do
pagamento. Isso amplia a lista de eventos da história 44 do PRD, que não citava autorização nem expiração.

### 8. Verificação do `held_amount`

O hold não está no ledger, então a cadeia da ADR-0006 não o protege. O job de verificação da ADR-0001
passa a conferir também, num snapshot consistente (`REPEATABLE READ`), que o `held_amount` de cada conta
de cliente é igual à soma dos `authorized_amount` dos pagamentos `AUTHORIZED` dessa conta. Divergência é
incidente.

### 9. Relação com a Q4 e o PRD

A Q4 previa uma tabela `hold` própria, com estados `ACTIVE`/`CAPTURED`/`VOIDED`/`EXPIRED`. Como cada
pagamento tem exatamente um hold, os dois viram uma linha só: o hold é o `authorized_amount` de um
pagamento `AUTHORIZED`, e o estado `ACTIVE` da Q4 é o `AUTHORIZED` daqui. Esta ADR prevalece sobre a Q4,
sobre o PRD (#3) e sobre os issues #21 a #24 nesses pontos e na regra de quem pode fazer cada operação.

## Consequências

- ✅ Toda combinação de operações tem resposta definida; o que não está na tabela é `409` sem efeito.
- ✅ Nenhum cliente movimenta dinheiro de uma conta alheia sem o consentimento do dono (T4).
- ✅ Saldo disponível correto sem lançamentos de reserva: o ledger registra só dinheiro que se moveu.
- ✅ Captura e expiração concorrentes resolvidas pela ordem fixa de locks.
- ⚠️ Captura única: não atende quem entrega um pedido em várias partes e quer capturar em várias vezes.
  Aceito na v1.
- ⚠️ O `held_amount` fica fora do ledger e da selagem; a proteção dele é a verificação da seção 8.
- ⚠️ Uma devolução pode falhar por falta de saldo do recebedor. Na v1 ele tenta de novo depois; não
  existe devolução "devendo".
- ⚠️ Um pagamento vencido segura o saldo do pagador por até um minuto, até o job passar.
- ⚠️ O pagador não consegue cancelar uma autorização que fez; só o recebedor, ou o vencimento, a libera.
  É o comportamento do cartão. Contestação pelo pagador (chargeback) está fora da v1.

## Alternativas consideradas

- **Hold como lançamento numa conta interna de reservas** — deixaria a reserva no ledger e na selagem,
  mas registraria como movimento algo que não moveu dinheiro, dobraria os lançamentos por pagamento e
  faria a conta de reservas participar de toda autorização.
- **Tabela `hold` separada do pagamento (como na Q4)** — rejeitada: com um hold por pagamento, seriam
  duas linhas com o mesmo ciclo de vida para manter em sincronia.
- **Várias capturas por autorização** — mais flexível, mas exige controlar o saldo restante do hold a
  cada captura e decidir quando ele é liberado. Fica para depois da v1.
- **A captura vencida mudar o estado para `EXPIRED` na hora** — liberaria o hold mais cedo, mas faria um
  `409` ter efeito e conflitaria com a regra de idempotência (falha não grava nada).
- **O cliente que autorizou poder devolver** — rejeitada: permitiria ao pagador tirar dinheiro da conta
  do recebedor sem o consentimento dele.
- **Lock otimista (`version`) no pagamento** — a `version` existe, mas para os eventos. O controle de
  concorrência segue o lock pessimista da ADR-0003, para manter uma regra só no projeto.

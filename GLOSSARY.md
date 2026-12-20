# Glossário

Termos do domínio como usados neste projeto. Nomes de código entre crases.

## Ledger

- **Conta** (`Account`): lugar onde dinheiro fica registrado. Tem dono, moeda e tipo.
  - **Conta de cliente**: pertence a um cliente da API.
  - **Conta interna**: pertence ao sistema. `settlement` guarda o dinheiro em trânsito com o liquidante
    externo; `fees` guarda tarifas.
- **Transação contábil** (`LedgerTransaction`): um fato de negócio registrado no ledger, formado por dois
  ou mais lançamentos que somam zero. Nunca muda depois de gravada.
- **Lançamento** (`Posting`): uma linha da transação contábil: conta, direção (débito ou crédito) e valor positivo.
- **Partidas dobradas**: método contábil em que todo valor debitado de uma conta é creditado em outra.
- **Débito / crédito**: as duas direções de um lançamento. Numa conta de cliente, crédito aumenta o saldo e débito diminui.
- **Saldo contábil** (`ledgerBalance`): soma dos lançamentos da conta.
- **Saldo disponível** (`availableBalance`): saldo contábil menos os holds ativos. É o que pode ser gasto.
- **Estorno** (`Reversal`): transação contábil que anula outra, com os lançamentos invertidos e referência à original.
  É a única forma de "desfazer" algo no ledger.

## Pagamentos

- **Transferência interna** (`InternalTransfer`): move dinheiro entre duas contas deste sistema; liquida na hora.
- **Transferência externa** (`ExternalTransfer`): envia dinheiro para fora pelo trilho de pagamento simulado
  (estilo Pix). Passa por `PENDING` → `SETTLED` ou `FAILED`.
- **Hold** (reserva): bloqueio de parte do saldo disponível sem movê-lo ainda, como na autorização de um cartão.
- **Autorização** (`Authorization`): cria um hold para um pagamento futuro.
- **Captura** (`Capture`): transforma um hold, total ou parcialmente, em lançamentos de verdade.
- **Cancelamento** (`Void`): libera um hold sem mover dinheiro.
- **Devolução** (`Refund`): devolve ao pagador, total ou parcialmente, um pagamento já capturado.
- **Liquidação** (`Settlement`): momento em que o dinheiro efetivamente troca de instituição.
- **Trilho de pagamento** (`PaymentRail`): a infraestrutura externa que liquida transferências (no Brasil, o SPI do Pix).
  Aqui ela é simulada.
- **`endToEndId`**: identificador único de uma transferência externa de ponta a ponta, como no Pix.
  É a chave que liga o ledger ao extrato do liquidante.
- **Chave Pix**: apelido (CPF, e-mail, telefone ou aleatória) que identifica a conta de destino.

## Confiabilidade

- **Chave de idempotência** (`Idempotency-Key`): identificador enviado pelo cliente que garante que repetir
  a mesma requisição não repete o efeito.
- **Outbox** (`OutboxEvent`): tabela onde eventos para fora são gravados na mesma transação dos lançamentos,
  para depois serem entregues.
- **Webhook**: notificação HTTP enviada ao cliente quando algo acontece com o dinheiro dele.
- **Conciliação** (`Reconciliation`): comparação entre o ledger e o extrato do liquidante para encontrar divergências.
- **Divergência** (`Discrepancy`): item que aparece só num lado, ou com valor diferente nos dois.

## Auditoria

- **Selagem** (`LedgerSeal`): registro, feito por um job depois do commit, que prende cada transação contábil
  a uma cadeia de HMAC (ADR-0006). Serve para detectar quem altera o passado com acesso direto ao banco.
- **Selo**: uma linha de `ledger_seal`: posição na cadeia, transação selada e o HMAC daquele elo.
- **Topo da cadeia** (*head*): o HMAC do selo mais recente.
- **Checkpoint** (âncora): linha de log com a posição e o topo da cadeia, publicada fora do banco. A verificação
  compara a cadeia com um checkpoint.

# ADR-0003: Controle de concorrência no débito de contas

- Status: aceita
- Data: 2026-12

## Contexto

Duas transferências da mesma conta chegam ao mesmo tempo. As duas leem saldo R$ 100, as duas
verificam "R$ 80 ≤ R$ 100" e as duas debitam: a conta fica com −R$ 60. É o gasto duplo (ameaça T1).
O nível de isolamento padrão do PostgreSQL (`READ COMMITTED`) não impede isso sozinho.

## Decisão

1. Toda operação que move dinheiro trava as linhas de `account_balance` envolvidas com
   `SELECT ... FOR UPDATE` **antes** de verificar o saldo.
2. As contas são travadas sempre em **ordem crescente de id**. A transferência A→B e a B→A travam
   na mesma ordem, o que elimina o deadlock entre elas.
3. A verificação de saldo disponível acontece depois do lock, dentro da mesma transação SQL que grava
   os lançamentos e atualiza os saldos.
4. Isolamento `READ COMMITTED`; a correção vem do lock explícito, não do nível de isolamento.
5. Contas internas muito disputadas (`settlement`, `fees`) não podem ficar negativas por regra de
   negócio diferente das contas de cliente; se o lock nelas virar gargalo, a decisão é revista (ver Consequências).
6. Cada operação que move dinheiro tem um teste de concorrência com Testcontainers: N threads sobre as
   mesmas contas, verificando que nenhum saldo fica negativo e que a soma global continua zero.

## Consequências

- ✅ Gasto duplo impossível enquanto todo caminho de escrita passa pelo lock (o teste garante).
- ✅ Simples de explicar e de testar; o comportamento sob disputa é espera, não erro.
- ⚠️ Operações sobre a mesma conta são serializadas. Uma conta interna usada por toda transação
  (ex.: `fees`) vira ponto de contenção. Aceito nesta escala; a saída conhecida é dividir a conta
  interna em várias sub-contas (sharding de saldo).
- ⚠️ Esquecer o lock em um caminho novo reabre o T1. Mitigado pela regra no `AGENTS.md` e pelos testes de concorrência.

## Alternativas consideradas

- **Lock otimista (`@Version`) com retry** — bom com pouca disputa; sob disputa gera retries em cascata
  e exige que toda a operação seja reexecutável. Rejeitada como padrão.
- **`SERIALIZABLE`** — correto, mas transfere o problema para erros de serialização que o cliente precisa repetir.
- **`UPDATE ... SET balance = balance - x WHERE balance >= x`** — atômico e rápido para uma conta, mas
  não cobre bem holds, várias contas na mesma operação e a hash chain. Pode ser usado como otimização futura.

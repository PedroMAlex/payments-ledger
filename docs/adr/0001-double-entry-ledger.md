# ADR-0001: Ledger de partidas dobradas com lançamentos imutáveis

- Status: aceita
- Data: 2026-12

## Contexto

O sistema guarda dinheiro de clientes e precisa responder, a qualquer momento, "quanto cada conta
tem e por quê". Um campo `balance` que o código soma e subtrai responde "quanto", mas não "por quê":
quando ele erra, não há trilha para descobrir onde. Bancos e fintechs resolvem isso com contabilidade
de partidas dobradas: todo movimento sai de algum lugar e entra em outro, e o histórico nunca muda.

## Decisão

1. **Conta** (`account`): tem dono, moeda e tipo. Além das contas de cliente, existem contas internas
   do sistema, como `settlement` (dinheiro em trânsito com o liquidante externo) e `fees`.
2. **Transação contábil** (`ledger_transaction`): um fato de negócio (uma transferência, uma captura,
   um estorno). Tem dois ou mais **lançamentos** (`ledger_posting`), cada um com conta, direção
   (débito ou crédito) e valor positivo.
3. **Invariante**: em toda transação contábil, soma dos débitos = soma dos créditos, todos na mesma moeda.
   Verificada no domínio (a transação não pode ser construída desbalanceada) e no banco (verificação
   na mesma transação SQL antes do commit).
4. **Imutabilidade**: lançamentos nunca são alterados nem apagados. A role do banco usada pela aplicação
   não tem `UPDATE` nem `DELETE` nas tabelas do ledger. Um erro se corrige com uma transação de estorno
   que referencia a original.
5. **Saldo**: a verdade é a soma dos lançamentos. Para não somar milhões de linhas a cada leitura,
   o saldo é materializado em `account_balance`, atualizado **na mesma transação SQL** dos lançamentos.
   Um job compara periodicamente o saldo materializado com a soma dos lançamentos.
6. **Saldo disponível** = saldo contábil − holds ativos (ver `GLOSSARY.md`).

## Consequências

- ✅ Todo centavo tem origem e destino rastreáveis (ameaças T6 e T7).
- ✅ "A soma de todos os lançamentos do sistema é zero" vira uma verificação simples e poderosa.
- ✅ Auditoria e conciliação partem de dados que não mudam.
- ⚠️ Mais linhas por operação (no mínimo duas por transferência) e mais tabelas que um `balance` simples.
- ⚠️ O saldo materializado é uma cópia; se divergir da soma, a soma vence e a divergência é um incidente.

## Alternativas consideradas

- **Campo `balance` na conta, alterado direto** — rejeitada: sem histórico, sem como provar ou reconstruir um saldo.
- **Event sourcing completo** — rejeitada nesta escala: o ledger já é um log de fatos imutáveis,
  sem a complexidade de projeções e replay de eventos.
- **Calcular o saldo sempre pela soma, sem materializar** — rejeitada: a leitura fica mais cara
  a cada lançamento e o lock de saldo (ADR-0003) precisa de uma linha para travar.

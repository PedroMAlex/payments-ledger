# ADR-0001: Ledger de partidas dobradas com lançamentos imutáveis

- Status: aceita
- Data: 2026-12
- Histórico: 2026-12-20 — revisada com o questionamento da Fase 2 (Q3, Q4, Q9 em `docs/notas/questionamento-fase-2.md`): saldo materializado só para contas de cliente, `held_amount` e job de verificação.
- Histórico: 2026-12-20 — a verificação passa a conferir o `held_amount` e a rodar em snapshot consistente (ADR-0007).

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
5. **Saldo**: a verdade é a soma dos lançamentos.
   - **Contas de cliente**: para não somar milhões de linhas a cada leitura, o saldo é materializado em
     `account_balance`, atualizado **na mesma transação SQL** dos lançamentos.
   - **Contas internas** (`settlement`, `fees`): não têm saldo materializado. O saldo delas é a soma dos
     lançamentos, calculada sob demanda (com índice por conta). Assim elas não viram uma linha disputada
     por toda transação do sistema (ver ADR-0003).
   - **Verificação**: um job, a cada 15 minutos e sob demanda por um endpoint de administração, compara o
     saldo materializado de cada conta de cliente com a soma dos seus lançamentos, e a soma global com zero.
     Também confere o `held_amount` contra os pagamentos autorizados (ADR-0007, seção 8). Tudo num
     snapshot consistente (`REPEATABLE READ`), para não acusar uma operação pela metade. Uma divergência é **incidente**: é registrada e gera alerta, e nunca é corrigida automaticamente,
     porque corrigir esconderia o bug que a causou.
6. **Saldo disponível** = saldo contábil − holds ativos (ver `GLOSSARY.md`). Hold não é lançamento, porque
   nenhum dinheiro mudou de lugar. O total reservado fica na coluna `held_amount` de `account_balance`,
   atualizada sob o mesmo lock dos lançamentos (ADR-0003). Assim o saldo disponível é
   `ledger_balance − held_amount`, sem somar holds a cada leitura.

## Consequências

- ✅ Todo centavo tem origem e destino rastreáveis (ameaças T6 e T7).
- ✅ "A soma de todos os lançamentos do sistema é zero" vira uma verificação simples e poderosa.
- ✅ Auditoria e conciliação partem de dados que não mudam.
- ⚠️ Mais linhas por operação (no mínimo duas por transferência) e mais tabelas que um `balance` simples.
- ⚠️ O saldo materializado é uma cópia; se divergir da soma, a soma vence e a divergência é um incidente.
- ⚠️ Ler o saldo de uma conta interna custa uma soma sobre os lançamentos dela. Aceito: é uma leitura
  rara (verificação, conciliação), e o ganho é tirar essas contas do caminho de escrita.

## Alternativas consideradas

- **Campo `balance` na conta, alterado direto** — rejeitada: sem histórico, sem como provar ou reconstruir um saldo.
- **Event sourcing completo** — rejeitada nesta escala: o ledger já é um log de fatos imutáveis,
  sem a complexidade de projeções e replay de eventos.
- **Calcular o saldo sempre pela soma, sem materializar** — rejeitada para contas de cliente: a leitura
  fica mais cara a cada lançamento e o lock de saldo (ADR-0003) precisa de uma linha para travar.
  Adotada para contas internas, que não têm checagem de saldo nem lock (item 5).

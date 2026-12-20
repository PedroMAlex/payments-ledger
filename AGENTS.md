# AGENTS.md — regras para agentes de IA neste repositório

Você escreve o código; um humano revisa e aprova cada mudança.
Leia `docs/threat-model.md`, `GLOSSARY.md` e todos os arquivos de `docs/adr/` antes da primeira mudança.

## Idioma

- **Código em inglês**: identificadores, pacotes, classes, métodos, comentários, javadoc,
  mensagens de log e de erro, nomes de tabela e coluna, rotas e campos JSON.
- **Todo o resto em português**: README, ADRs, threat model, PRD, `docs/`, issues,
  pull requests, descrições de label e mensagens de commit.
- O prefixo do Conventional Commits continua o padrão (`feat:`, `fix:`, `docs:`…);
  a descrição depois dele é em português.

## Fluxo de trabalho

- Trabalhe numa branch e abra um **pull request**. Nunca faça push na `main` nem na `develop`.
- Um assunto por PR. Prefira PRs com menos de ~400 linhas alteradas.
- A descrição do PR deve trazer: **o que** mudou, **por quê**, **como foi testado**
  e **qual ADR ou ameaça** (T1–T9) ele toca, se houver.
- Se uma tarefa for ambígua ou conflitar com uma ADR, pare e pergunte no PR em vez de adivinhar.

## Arquitetura (ADR-0005)

- `domain` não importa nada fora da JDK. Nenhuma anotação ou tipo de Spring, JPA ou JDBC.
- `application` depende só de `domain`.
- Adapters nunca dependem uns dos outros.
- Só `adapters.out.persistence` usa JPA, JDBC ou SQL.
- `domain` e `application` nunca usam `double`, `float`, `Double` ou `Float`.
- Os testes ArchUnit são a fonte da verdade. Se reprovarem, corrija o código, não o teste.

## Dinheiro e ledger (ADR-0001 a ADR-0004)

- Todo valor monetário é um `Money` (centavos em `long` + moeda). Nunca `double`, nunca
  `BigDecimal` solto pelo código, nunca aritmética sem `Math.addExact`/`Math.subtractExact`.
- Na API, valores trafegam como inteiro em centavos (`"amount": 1050` = R$ 10,50). Zero e negativo são rejeitados.
- Lançamentos do ledger são **imutáveis**. Nunca escreva `UPDATE` ou `DELETE` em `ledger_posting`
  ou `ledger_transaction`. Corrigir um erro é lançar um estorno, nunca editar o passado.
- Toda transação contábil fecha em zero: soma dos débitos = soma dos créditos, na mesma moeda.
  Isso é verificado no domínio **e** no banco.
- Todo endpoint que move dinheiro exige o header `Idempotency-Key`.
- Ao travar contas, trave sempre em **ordem crescente de id** (`SELECT ... FOR UPDATE`), para não criar deadlock.
- Eventos para fora (webhooks) saem **só** pelo outbox, gravado na mesma transação do lançamento.

## Selagem do ledger (ADR-0006)

- Só o job selador escreve em `ledger_seal`, e nunca com `UPDATE` ou `DELETE`.
- Nunca sele dentro da transação de escrita: isso travaria a cabeça da cadeia e serializaria o sistema.
- A chave de selagem vem de arquivo ou variável de ambiente; nunca do banco, do repositório ou de um teste
  commitado. Nunca a registre em log nem a inclua em exceções.
- A forma canônica de uma transação contábil, que entra no HMAC, é contrato: mudá-la invalida a cadeia inteira.

## Ciclo de vida do pagamento (ADR-0007)

- A tabela de transições da ADR-0007 é a fonte da verdade; qualquer outra operação responde `409` sem efeito.
- Quem é debitado decide: só o dono do pagador autoriza; só o dono do recebedor captura, cancela e devolve.
- Ordem de locks: contas de cliente (ordem crescente de id) e depois a linha do pagamento. Nunca o inverso,
  e o job de expiração usa uma transação por pagamento.

## Transferência externa (ADR-0008)

- Nunca chame o trilho de pagamento dentro de uma transação SQL: reserve o comando, chame fora, registre o resultado.
- Leia as respostas pela tabela da ADR-0008: timeout, "em processamento" e "`endToEndId` duplicado" **nunca** são recusa.
- Reenvie só dentro da janela de reenvio, sempre para o destino gravado na criação.

## Dados pessoais

- Nunca registre em log, imprima, serialize em erro nem inclua em exceções: documento (CPF/CNPJ),
  chave Pix completa, API keys ou segredos de webhook. Use os tipos de valor mascarado.
- Nunca commite segredos. Os testes geram API keys e segredos de webhook em tempo de execução.

## Testes

- Todo caso de uso tem testes unitários na camada domain/application, sem Spring.
- Mudanças de persistência e de API têm testes de integração com **Testcontainers** (PostgreSQL).
- Toda operação que move dinheiro tem um **teste de concorrência**: N requisições paralelas
  sobre as mesmas contas, provando que nenhum saldo de conta de cliente fica negativo e que a soma global do ledger continua zero.
- Comportamento relevante para a segurança precisa de um teste que prove também o caso de falha
  (ex.: a mesma `Idempotency-Key` com outro corpo deve ser recusada; um cliente que tenta debitar
  conta de outro deve receber o mesmo erro que "conta não encontrada").
- O CI precisa estar verde antes de pedir revisão.

## Exige aprovação humana explícita — não faça por conta própria

- Alterar ou apagar regras ArchUnit, ADRs, o threat model ou o glossário.
- Adicionar uma dependência nova (explique no PR o porquê e o que foi considerado).
- Mudar o esquema das tabelas do ledger, a regra de idempotência, a ordem de locks ou a selagem do ledger (ADR-0006).
- Alterar uma migração Flyway já mergeada (crie uma nova).
- Desabilitar, pular ou enfraquecer qualquer teste.

## Estilo

- Java 21+, Spring Boot estável mais recente, Maven.
- Classes pequenas, nomes explícitos, nada de one-liners espertos em código que mexe com dinheiro.
- Comentários explicam o *porquê*, não o *quê*.

## Branches

- `main` guarda só releases. Ela muda por um pull request de release vindo da `develop`, revisado por um humano.
- `develop` é a branch de integração e a padrão. Toda branch de trabalho nasce da `develop`
  e volta para ela por pull request.
- Nomes de branch: `feat/<slug>`, `fix/<slug>`, `docs/<slug>`, `chore/<slug>`, `test/<slug>`.
- Mensagens de commit seguem o Conventional Commits (`feat:`, `fix:`, `docs:`, `test:`, `chore:`, `refactor:`).
- Agentes nunca fazem merge. Quem faz o merge é o revisor humano.

## Agent skills

### Issue tracker

Os issues ficam no GitHub Issues deste repositório, com um milestone por semana do roadmap. Ver `docs/agents/issue-tracker.md`.

### Triage labels

Quatro labels de tipo (`bug`, `enhancement`, `docs`, `security`) mais os papéis de triagem, com `needs-review` no lugar de `needs-triage`. Ver `docs/agents/triage-labels.md`.

### Domain docs

Contexto único: `GLOSSARY.md` e `docs/adr/` na raiz. Ver `docs/agents/domain.md`.

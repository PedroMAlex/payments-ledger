# ADR-0006: Selagem do ledger com cadeia de HMAC e âncora no log

- Status: aceita
- Data: 2026-12
- Histórico: 2026-12-20 — criada a partir do questionamento da Fase 2 (Q2 em `docs/notas/questionamento-fase-2.md`).

## Contexto

O ledger é append-only: a role da aplicação não tem `UPDATE` nem `DELETE` nas tabelas de transação
contábil e lançamento (ADR-0001). Isso **previne** que a aplicação, ou alguém que roube a credencial dela,
altere o passado. Não previne um **insider**, alguém de dentro com **outra** role com escrita no banco:
um DBA, um script de migração ou um invasor com credencial administrativa. Contra ele, o modelo de
ameaças promete **detecção** (T7): editar ou apagar uma transação contábil já registrada precisa deixar
rastro verificável.

Duas soluções óbvias não funcionam:

- **Cadeia de SHA-256 simples.** Cada elo seria `SHA-256(elo anterior + transação)`. Quem escreve no
  banco altera uma transação e recalcula todos os elos seguintes; a verificação continua dizendo
  "íntegra". Um hash sem segredo não prova nada para quem pode reescrever tudo.
- **Calcular o elo dentro da transação de escrita.** Cada elo depende do anterior, então toda escrita
  precisaria travar a cabeça da cadeia. Isso serializa **todas** as transferências do sistema numa fila
  única, justamente o que a ADR-0003 evita ao travar só as contas de cliente envolvidas.

## Decisão

### 1. Algoritmo e chave

- Cada elo é um **HMAC-SHA256**. Sem a chave, ninguém consegue produzir um elo válido.
- A chave de selagem tem 256 bits aleatórios. Ela é lida de um arquivo (`LEDGER_SEAL_KEY_PATH`) ou de
  uma variável de ambiente (`LEDGER_SEAL_KEY`) e **nunca** fica no banco, no repositório nem no log.
- Falha fechada: o serviço não sobe sem a chave.
- Cada selo registra o identificador da chave usada (`key_id`), e esse identificador entra no HMAC.
  A rotação da chave fica fora da v1; o campo existe para que uma rotação futura não exija reescrever a cadeia.

### 2. Onde o selo fica

O selo **não** é uma coluna de `ledger_transaction`: o job selador precisaria de `UPDATE` numa tabela
append-only. Os selos ficam numa tabela própria, `ledger_seal`, também append-only para a role da aplicação:

| Coluna | Conteúdo |
|---|---|
| `chain_position` | Posição na cadeia, contínua a partir de 1, atribuída na selagem. Chave primária. |
| `transaction_id` | Transação contábil selada. Única. |
| `key_id` | Chave usada |
| `mac` | HMAC do elo |
| `sealed_at` | Momento da selagem. Só informativo: não entra no HMAC. |

O **topo da cadeia** (o *head*) é o `mac` da maior `chain_position`. Não existe tabela separada para ele.

### 3. O que entra em cada elo

```
mac(n) = HMAC-SHA256(chave, mac(n-1) || n || key_id || forma_canônica(transação n))
mac(0) = HMAC-SHA256(chave, "payments-ledger:genesis")
```

A forma canônica é texto UTF-8, um campo por linha, em ordem fixa, e **cada valor leva o seu tamanho**:
`nome=<tamanho em bytes>:<valor>`. Um campo ausente é escrito `nome=null`. Com o tamanho na frente, um
valor que contenha `\n`, `=` ou `:` não consegue se passar por outro campo. Os campos, nesta ordem:

1. id da transação, tipo, referência, transação estornada (se houver);
2. data de criação em UTC, no formato ISO-8601 com exatamente 6 casas de fração de segundo (a precisão
   do PostgreSQL);
3. cada lançamento, ordenado por conta, direção e valor: conta, direção (`DEBIT` ou `CREDIT`), valor em
   centavos como inteiro decimal sem zeros à esquerda, moeda.

A forma canônica é contrato: mudar qualquer regra acima invalida a cadeia inteira.

### 4. Ordem de selagem

A sequência do PostgreSQL não serve como posição na cadeia: um rollback consome números, deixando
buracos, e uma transação com número menor pode commitar depois de uma com número maior. Por isso:

- Um **job selador** roda a cada 5 segundos, fora do caminho de escrita, e só ele escreve em `ledger_seal`.
- A cada execução ele lê as transações contábeis **já commitadas** e ainda sem selo, em ordem de sequência,
  e atribui a cada uma a próxima `chain_position`. Uma transação que commitou atrasada entra no lote
  seguinte, com uma posição maior: a cadeia segue a ordem de selagem, não a de criação, e isso é seguro
  porque a posição entra no HMAC.
- O lote é uma única transação SQL que começa com `pg_try_advisory_xact_lock`. Se outro processo já
  estiver selando (por exemplo, dois processos vivos durante um deploy), este desiste até a próxima
  execução. A chave primária em `chain_position` e a unicidade de `transaction_id` são a garantia final.
- Se o processo cair no meio, o lote faz rollback e a próxima execução recomeça da última posição selada.

### 5. Âncora fora do banco

A cadeia sozinha não pega o **corte da ponta**: quem apaga as últimas transações e os selos delas deixa
uma cadeia menor, mas válida. Pior: quem apaga os selos mais recentes e edita as transações faz o próprio
job selador recalcular selos válidos para o conteúdo adulterado. A defesa é publicar o topo da cadeia fora
do banco assim que ele muda:

- **Ao fim de cada lote que selou algo**, e também a cada hora e no desligamento do serviço, o job escreve
  no log da aplicação, em nível `INFO`, uma linha estruturada:
  `ledger checkpoint position=<n> head=<mac em hex> at=<instante UTC>`.
- Opcionalmente, a mesma linha é acrescentada a um arquivo (`LEDGER_CHECKPOINT_FILE`).
- Como cada selo novo é ancorado em segundos, re-selar uma posição já publicada gera um `head` diferente
  do que está no log, e a verificação acusa.
- A âncora só vale o quanto o destino do log está fora do alcance do insider e é guardado por inteiro.
  Em produção, o log iria para um armazenamento separado do banco, sem amostragem e com retenção longa.

### 6. Verificação

- Endpoint de administração: `POST /v1/admin/ledger/chain/verify`, recebendo um checkpoint
  (`position` e `head`) tirado do log, normalmente o mais recente.
- A verificação roda num snapshot consistente (`REPEATABLE READ`), para não ver um lote pela metade,
  recalcula a cadeia desde o início até a posição do checkpoint e compara o resultado com o `head`.
- Resposta: `INTACT`, `INCOMPLETE` ou `BROKEN`. `BROKEN` vem com a **primeira posição quebrada** e o motivo:

| Motivo | O que aconteceu |
|---|---|
| `MAC_MISMATCH` | O conteúdo de uma transação ou de um lançamento selado foi alterado |
| `MISSING_TRANSACTION` | Existe selo, mas a transação contábil dele sumiu |
| `MISSING_SEAL` | Falta um selo no meio da cadeia (posição pulada) |
| `TRUNCATED` | A cadeia termina antes da posição do checkpoint |
| `HEAD_MISMATCH` | A cadeia chega à posição, mas com um `head` diferente do registrado no log |

- `INCOMPLETE` significa que a cadeia confere, mas há transações commitadas há mais de 1 minuto ainda sem
  selo. Ou o job selador parou, ou alguém apagou selos recentes; nos dois casos é preciso investigar.

### 7. Relação com o PRD e os issues

Esta ADR refina o que o PRD (#3) e os issues #31 e #32 descreviam, e prevalece sobre eles:

- O PRD previa uma coluna `mac` em `ledger_transaction` e uma tabela de "topo da cadeia". Os dois viram
  a tabela `ledger_seal` (seção 2).
- O PRD e o #32 falavam em `seq` no checkpoint e na verificação. O campo passa a ser `position`, porque
  a posição na cadeia não é a sequência do PostgreSQL (seção 4).

## Consequências

- ✅ Editar ou apagar uma transação já selada e ancorada é detectável, inclusive por quem tem escrita
  total no banco (T7).
- ✅ A selagem não trava nada no caminho de escrita: as transferências continuam presas só aos locks da ADR-0003.
- ✅ A verificação aponta onde a cadeia quebrou, não só que quebrou.
- ⚠️ Existe uma janela de alguns segundos entre o commit e a selagem, e outra entre a selagem e a linha
  de checkpoint chegar ao log. Uma alteração feita dentro dessa janela não é detectada pela cadeia.
- ⚠️ A cadeia não detecta uma transação **falsa inserida** antes da selagem: ela seria selada como qualquer
  outra. Esse caso fica para a verificação global (a soma continua zero só se a fraude for balanceada) e,
  principalmente, para a conciliação com o liquidante (T8).
- ⚠️ HMAC é simétrico: só quem tem a chave verifica. Um auditor externo precisa confiar no serviço que
  roda a verificação. Assinatura digital resolveria isso (ver Alternativas).
- ⚠️ Quem tem root no host lê a chave e consegue forjar a cadeia. Isso está fora de escopo no modelo de ameaças.
- ⚠️ Falha fechada tem custo: sem a chave, o serviço não sobe, e perdê-la impede verificar a cadeia
  antiga. A chave precisa de backup fora do banco.
- ⚠️ A verificação percorre a cadeia inteira (custo linear). Aceito nesta escala; uma melhoria futura é
  verificar só a partir de um checkpoint já confirmado.

## Alternativas consideradas

- **Cadeia de SHA-256 sem segredo** — rejeitada: quem escreve no banco recalcula a cadeia inteira.
- **Selar na própria transação de escrita** — rejeitada: serializa todas as escritas numa fila única e
  contradiz a ADR-0003.
- **HMAC por linha, sem encadear** — detecta edição, mas não detecta remoção de uma linha inteira.
- **Assinatura digital (Ed25519) no lugar de HMAC** — permitiria que terceiros verificassem sem a chave
  secreta, mas exige gestão de par de chaves. Pode ser revisitada se auditores externos precisarem verificar.
- **Triggers no PostgreSQL** — rejeitada: quem tem a role certa desliga o trigger.
- **Checkpoint só de hora em hora** — rejeitada: dá ao insider uma hora para apagar selos recentes,
  editar as transações e deixar o próprio job selá-las de novo.
- **Armazenamento imutável externo (WORM, serviço de log imutável)** — o ideal para a âncora em produção,
  mas fora do escopo da v1. O log da aplicação faz esse papel aqui.

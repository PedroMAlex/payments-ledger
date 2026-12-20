# Modelo de ameaças

Status: rascunho v1 — revisado ao fim de cada semana do roadmap.

## 1. O que protegemos (ativos)

| Ativo | Por que importa |
|---|---|
| Saldos das contas | É dinheiro dos clientes. Um saldo errado é prejuízo para alguém. |
| Integridade do ledger | O ledger é a fonte da verdade contábil. Se ele puder ser editado, nenhum saldo é confiável. |
| Credenciais de cliente (API keys) | Quem tem uma pode mover o dinheiro daquele cliente. |
| Segredos de webhook | Quem tem um pode forjar notificações de pagamento em nome do sistema. |
| Dados pessoais (nome, CPF/CNPJ, chave Pix) | Dados protegidos pela LGPD; vazá-los tem custo legal e de reputação. |
| Log de auditoria | Evidência de quem moveu o quê. Inútil se puder ser editado em silêncio. |

## 2. De quem protegemos (atores)

- **Atacante externo** com acesso de rede à API, sem credenciais.
- **Cliente legítimo que extrapola** — tenta movimentar contas de outro cliente, gastar mais do
  que tem ou explorar repetição e concorrência de requisições.
- **Atacante na rede do recebedor do webhook** — tenta forjar ou reenviar notificações.
- **Insider com acesso ao banco** que tenta alterar lançamentos ou apagar rastros.

## 3. Fronteiras de confiança

```
[client app] --HTTPS + API key + Idempotency-Key--> [ledger API] --SQL--> [PostgreSQL]
                                                         |
                                                         +--webhook (HMAC)--> [client endpoint]
                                                         |
                                                         +--transfer order--> [simulated payment rail]
                                                         |
                                     [settlement statement CSV] --import--> [reconciliation job]
```

- Tudo que chega pela API é **não confiável** até ser validado: valores, moedas, ids de conta.
- O trilho de pagamento simulado (estilo SPI/Pix) e o extrato de liquidação são **externos**:
  podem atrasar, duplicar ou divergir do nosso ledger.
- O banco é confiável para guardar, mas **não** para garantir sozinho as regras de negócio:
  o domínio valida, e o banco repete as invariantes críticas (constraints e permissões).

## 4. Ameaças e mitigações

| # | Ameaça | Mitigação |
|---|---|---|
| T1 | **Gasto duplo por concorrência**: duas transferências simultâneas da mesma conta passam na checagem de saldo e o saldo fica negativo | Lock pessimista nas contas envolvidas (`SELECT ... FOR UPDATE`), em ordem crescente de id, e checagem de saldo **depois** do lock (ADR-0003). Testes de concorrência obrigatórios. |
| T2 | **Requisição repetida**: retry do cliente, timeout de rede ou replay malicioso debita duas vezes | `Idempotency-Key` obrigatória em toda operação que move dinheiro; a mesma chave devolve a mesma resposta; a mesma chave com outro corpo é recusada (ADR-0004). |
| T3 | **Valor adulterado**: valor negativo, zero, com casas decimais demais ou que estoura `long` | `Money` em centavos com moeda explícita; zero e negativo rejeitados na borda; aritmética com `Math.addExact` (ADR-0002). |
| T4 | **IDOR**: um cliente movimenta ou consulta conta de outro | Toda requisição autenticada por API key; a posse da conta de origem é verificada no caso de uso. Conta alheia e inexistente devolvem o mesmo erro. |
| T5 | **Webhook forjado ou reenviado**: o recebedor aceita uma notificação falsa de pagamento | Webhook assinado com HMAC-SHA256 sobre `timestamp.corpo`, segredo por cliente; o recebedor rejeita assinatura inválida e timestamp fora da janela; cada evento tem id único para deduplicação. |
| T6 | **Ledger desbalanceado por falha parcial**: o processo cai entre o débito e o crédito | Lançamentos e atualização de saldo numa única transação SQL; a transação contábil só existe se fechar em zero; verificação global "soma de tudo = 0" (ADR-0001). |
| T7 | **Insider altera o passado**: edita ou apaga um lançamento para esconder um desvio | Ledger append-only: a role da aplicação não tem `UPDATE`/`DELETE` nas tabelas do ledger; correção só por estorno; hash chain sobre as transações contábeis com verificação. |
| T8 | **Divergência de conciliação esconde fraude ou bug**: o extrato do liquidante e o ledger discordam e ninguém percebe | Job de conciliação casa cada transferência externa pelo `endToEndId` e reporta: faltando no extrato, sobrando no extrato e valor divergente. Divergência nunca é "corrigida" em silêncio. |
| T9 | **Vazamento de dados pessoais** por logs, erros ou respostas | Tipos mascarados para documento e chave Pix; teste que procura esses valores nos logs; erros genéricos para o cliente. |

## 5. Fora de escopo (declarado explicitamente)

- Integração real com o Pix, o SPI ou o Banco Central; o trilho é simulado.
- Cartões, adquirência e bandeiras reais.
- Múltiplas moedas e câmbio (a v1 só aceita BRL, mas o modelo carrega a moeda).
- Prevenção a fraude e análise de comportamento (antifraude, KYC, PLD).
- Um atacante com root no host da aplicação ou com credencial de superusuário do banco.
- Alta disponibilidade, múltiplas instâncias e replicação.

## 6. Questões em aberto

- Contas de cliente podem ficar negativas (cheque especial)? (Tendência: não na v1.)
- O saldo materializado deve ser verificado contra a soma dos lançamentos a cada escrita ou por job periódico?
- Por quanto tempo uma `Idempotency-Key` é guardada? (Tendência: 24 horas.)

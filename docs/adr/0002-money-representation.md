# ADR-0002: Representação de dinheiro

- Status: aceita
- Data: 2026-12
- Histórico: 2026-12-20 — revisada com o questionamento da Fase 2 (Q8 em `docs/notas/questionamento-fase-2.md`): limite por operação.

## Contexto

`0.1 + 0.2` em ponto flutuante não é `0.3`. Em dinheiro, esse tipo de erro vira centavo sumindo
ou aparecendo. Além do tipo numérico, é preciso decidir como a moeda acompanha o valor e como o valor
trafega na API, onde clientes em JavaScript também usam ponto flutuante.

## Decisão

1. Um value object `Money` no domínio: `long amountMinor` (centavos) + `Currency` (ISO 4217).
2. Operações entre `Money` de moedas diferentes lançam exceção. A v1 só aceita `BRL`, mas a moeda
   viaja junto desde o início.
3. Toda soma e subtração usa `Math.addExact` / `Math.subtractExact`: overflow lança exceção em vez
   de virar um número negativo (ameaça T3).
4. Valores de movimentação são **estritamente positivos**. A direção (débito ou crédito) é um campo
   separado, nunca o sinal do número.
5. Na API JSON, o valor é um inteiro em centavos e a moeda é explícita:
   `{"amount": 1050, "currency": "BRL"}` = R$ 10,50.
6. No banco, `BIGINT` para valores e `CHAR(3)` para moeda, com `CHECK (amount > 0)` nos lançamentos.
7. `double`, `float` e wrappers são proibidos em `domain` e `application` (regra ArchUnit, ADR-0005).
8. **Limite por operação**: nenhuma movimentação passa de um teto configurável, por padrão
   **R$ 1.000.000,00** (100.000.000 centavos). Como a v1 só aceita BRL, o teto é um só; com mais moedas,
   ele passaria a ser por moeda. Ele é validado na borda da API e no domínio, e um valor
   acima responde `422`. O teto é regra de negócio e também mantém os valores muito abaixo de 2⁵³, o maior
   inteiro que clientes JavaScript representam com exatidão.

## Consequências

- ✅ Aritmética exata e rápida; sem configuração de escala e arredondamento espalhada pelo código.
- ✅ O JSON não depende de como cada linguagem interpreta números decimais.
- ⚠️ Moedas com outra quantidade de casas (JPY tem 0, BHD tem 3) exigiriam a escala por moeda; fora do escopo da v1.
- ⚠️ Cálculos com percentual (tarifas, juros) precisarão de uma regra de arredondamento explícita
  quando surgirem; ela será uma ADR própria.

## Alternativas consideradas

- **`double`** — rejeitada: imprecisão binária.
- **`BigDecimal`** — correto, mas exige disciplina de escala e `RoundingMode` em cada operação,
  e `equals` considera a escala (`1.0` ≠ `1.00`). Pode ser usado internamente num cálculo de tarifa futuro.
- **Valor decimal como string na API (`"10.50"`)** — aceitável e comum; rejeitada por simplicidade,
  já que inteiro em centavos não exige parse de decimal no cliente.

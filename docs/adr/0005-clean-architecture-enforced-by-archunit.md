# ADR-0005: Clean Architecture verificada pelo ArchUnit

- Status: aceita
- Data: 2026-12

## Contexto

A maior parte do código será escrita por agentes de IA, via pull requests. Agentes são rápidos,
mas tendem a pegar atalhos entre camadas (um controller chamando um repository, o domínio importando
Spring, um `double` aparecendo num cálculo de valor). Revisão de código sozinha não pega toda violação.
As regras de arquitetura precisam ser **executáveis**, para que o build reprove antes da revisão.

## Decisão

Pacotes, sob `io.github.pedromalex.ledger`:

```
domain/              entidades, value objects (Money), serviços de domínio, portas (interfaces)
application/         casos de uso; depende só de domain
adapters/
  in/web/            controllers REST, DTOs de requisição/resposta, filtro de Idempotency-Key
  out/persistence/   entidades JPA, repositories, consultas com lock
  out/webhook/       cliente HTTP que entrega webhooks assinados
  out/rail/          trilho de pagamento externo simulado
config/              ligação do Spring
```

Regras, verificadas por testes ArchUnit que rodam no CI:

1. `domain` não depende de **nada** fora da JDK: nada de Spring, JPA ou JDBC.
2. `application` depende só de `domain`.
3. `adapters` podem depender de `application` e `domain`; nunca o contrário.
4. Adapters não dependem uns dos outros (`in.web` nunca toca `out.persistence`).
5. Nenhum ciclo entre pacotes.
6. Só `adapters.out.persistence` pode importar `jakarta.persistence`, `org.springframework.jdbc` ou `java.sql`.
7. Nenhuma classe de `domain` ou `application` declara campo, parâmetro ou retorno do tipo
   `double`, `float`, `Double` ou `Float` (ADR-0002).

## Consequências

- ✅ Violações reprovam o build, sejam escritas por uma pessoa ou por um agente.
- ✅ O domínio (onde estão as regras de dinheiro) continua testável com testes unitários simples.
- ✅ Trocar o trilho simulado por um real toca um único adapter.
- ⚠️ Mais código de mapeamento entre camadas (DTO ↔ domínio ↔ entidade JPA). Aceito.
- ⚠️ As próprias regras ArchUnit podem ser enfraquecidas por um agente. Regra: mudanças nos testes de
  arquitetura exigem aprovação humana explícita (ver `AGENTS.md`).

## Alternativas consideradas

- **Camadas só por tipo técnico (controller/service/repository)** — rejeitada: deixa o domínio vazar
  para a persistência e para o código de framework.
- **Módulos Maven separados** — isolamento mais forte, mas configuração mais pesada; pode ser revisitado.

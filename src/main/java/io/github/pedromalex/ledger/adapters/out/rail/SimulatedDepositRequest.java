package io.github.pedromalex.ledger.adapters.out.rail;

/** Body of {@code POST /simulator/deposits}: another institution sends {@code amount} to {@code accountId}. */
record SimulatedDepositRequest(String endToEndId, String accountId, Long amount, String currency) {
}

package io.github.pedromalex.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.AdminKeyNotRevocableException;
import io.github.pedromalex.ledger.domain.AdminRoleRequiredException;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.ClientNotFoundException;
import org.junit.jupiter.api.Test;

class RevokeApiKeyTest {

    private final InMemoryClientRepository clients = new InMemoryClientRepository();
    private final RevokeApiKey revoke = new RevokeApiKey(clients);
    private final Client admin = TestClients.admin();

    @Test
    void theAdministratorRevokesAClientsKey() {
        Client client = TestClients.client("Fintech A");
        clients.create(client);

        revoke.revoke(admin, client.id());

        assertThat(clients.findById(client.id()).orElseThrow().isRevoked()).isTrue();
    }

    // Revoking twice is harmless and keeps the moment of the first revocation.
    @Test
    void revokingAgainKeepsTheKeyRevoked() {
        Client client = TestClients.client("Fintech A");
        clients.create(client);
        revoke.revoke(admin, client.id());
        Client firstRevocation = clients.findById(client.id()).orElseThrow();

        revoke.revoke(admin, client.id());

        assertThat(clients.findById(client.id())).contains(firstRevocation);
    }

    @Test
    void aClientCannotRevokeKeys() {
        Client victim = TestClients.client("Fintech A");
        clients.create(victim);

        assertThatThrownBy(() -> revoke.revoke(TestClients.client("Fintech B"), victim.id()))
                .isInstanceOf(AdminRoleRequiredException.class);
        assertThat(clients.findById(victim.id()).orElseThrow().isRevoked()).isFalse();
    }

    @Test
    void anUnknownClientIsNotFound() {
        assertThatThrownBy(() -> revoke.revoke(admin, ClientId.random()))
                .isInstanceOf(ClientNotFoundException.class);
    }

    // The bootstrap token works once, so a revoked administrator key could never be replaced.
    @Test
    void theAdministratorKeyCannotBeRevoked() {
        clients.create(admin);

        assertThatThrownBy(() -> revoke.revoke(admin, admin.id()))
                .isInstanceOf(AdminKeyNotRevocableException.class);
        assertThat(clients.findById(admin.id()).orElseThrow().isRevoked()).isFalse();
    }
}

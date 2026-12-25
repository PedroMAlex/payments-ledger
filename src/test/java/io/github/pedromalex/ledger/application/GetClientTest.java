package io.github.pedromalex.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.AdminRoleRequiredException;
import io.github.pedromalex.ledger.domain.ApiKey;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.ClientNotFoundException;
import io.github.pedromalex.ledger.domain.ClientRole;
import org.junit.jupiter.api.Test;

class GetClientTest {

    private final InMemoryClientRepository clients = new InMemoryClientRepository();
    private final GetClient getClient = new GetClient(clients);

    private final Client admin = new Client(ClientId.random(), "admin", ClientRole.ADMIN, ApiKey.generate().hash());
    private final Client fintech = new Client(ClientId.random(), "Fintech A", ClientRole.CLIENT, ApiKey.generate().hash());

    @Test
    void theAdministratorReadsAClient() {
        clients.create(fintech);

        assertThat(getClient.get(admin, fintech.id())).isEqualTo(fintech);
    }

    @Test
    void anUnknownClientIsNotFound() {
        assertThatThrownBy(() -> getClient.get(admin, ClientId.random()))
                .isInstanceOf(ClientNotFoundException.class);
    }

    @Test
    void aClientCannotReadClients() {
        clients.create(fintech);

        assertThatThrownBy(() -> getClient.get(fintech, fintech.id()))
                .isInstanceOf(AdminRoleRequiredException.class);
    }
}

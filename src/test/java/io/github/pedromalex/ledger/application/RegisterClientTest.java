package io.github.pedromalex.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.AdminRoleRequiredException;
import io.github.pedromalex.ledger.domain.ApiKey;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.ClientRole;
import io.github.pedromalex.ledger.domain.InvalidClientNameException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class RegisterClientTest {

    private final InMemoryClientRepository clients = new InMemoryClientRepository();
    private final RegisterClient registerClient = new RegisterClient(clients);

    private final Client admin = new Client(ClientId.random(), "admin", ClientRole.ADMIN, ApiKey.generate().hash());

    @Test
    void theAdministratorRegistersAClientAndReceivesItsKey() {
        IssuedApiKey issued = registerClient.register(admin, "  Fintech Exemplo ");

        assertThat(issued.client().role()).isEqualTo(ClientRole.CLIENT);
        assertThat(issued.client().name()).isEqualTo("Fintech Exemplo");
        assertThat(issued.client().apiKeyHash()).isEqualTo(issued.apiKey().hash());
        assertThat(clients.findById(issued.client().id())).contains(issued.client());
    }

    @Test
    void everyClientGetsADifferentKey() {
        IssuedApiKey first = registerClient.register(admin, "Fintech A");
        IssuedApiKey second = registerClient.register(admin, "Fintech B");

        assertThat(first.apiKey()).isNotEqualTo(second.apiKey());
        assertThat(first.client().id()).isNotEqualTo(second.client().id());
    }

    @Test
    void aClientCannotRegisterAnotherClient() {
        Client client = registerClient.register(admin, "Fintech A").client();

        assertThatThrownBy(() -> registerClient.register(client, "Fintech B"))
                .isInstanceOf(AdminRoleRequiredException.class);
        assertThat(clients.size()).isEqualTo(1);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "Fintech\nExemplo"})
    void refusesAMissingOrMalformedName(String name) {
        assertThatThrownBy(() -> registerClient.register(admin, name))
                .isInstanceOf(InvalidClientNameException.class);
        assertThat(clients.size()).isZero();
    }

    @Test
    void refusesANameLongerThanTheColumn() {
        String tooLong = "F".repeat(Client.MAX_NAME_LENGTH + 1);

        assertThatThrownBy(() -> registerClient.register(admin, tooLong))
                .isInstanceOf(InvalidClientNameException.class);
    }
}

package io.github.pedromalex.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.ApiKey;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.ClientRole;
import io.github.pedromalex.ledger.domain.UnauthenticatedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class AuthenticateApiKeyTest {

    private final InMemoryClientRepository clients = new InMemoryClientRepository();
    private final AuthenticateApiKey authenticate = new AuthenticateApiKey(clients);

    @Test
    void aRegisteredKeyIdentifiesItsClient() {
        ApiKey key = ApiKey.generate();
        Client client = new Client(ClientId.random(), "Fintech A", ClientRole.CLIENT, key.hash());
        clients.create(client);

        assertThat(authenticate.authenticate(key.reveal())).isEqualTo(client);
    }

    @Test
    void aWellFormedKeyThatWasNeverIssuedIsRefused() {
        String neverIssued = ApiKey.generate().reveal();

        assertThatThrownBy(() -> authenticate.authenticate(neverIssued))
                .isInstanceOf(UnauthenticatedException.class);
    }

    // A revoked key fails exactly like one never issued: nobody learns that it once worked.
    @Test
    void aRevokedKeyIsRefused() {
        ApiKey key = ApiKey.generate();
        Client client = new Client(ClientId.random(), "Fintech A", ClientRole.CLIENT, key.hash());
        clients.create(client);
        clients.revoke(client.id());

        assertThatThrownBy(() -> authenticate.authenticate(key.reveal()))
                .isInstanceOf(UnauthenticatedException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"plk_short", "not-a-key", "PLK_AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"})
    void aMalformedKeyIsRefused(String presented) {
        assertThatThrownBy(() -> authenticate.authenticate(presented))
                .isInstanceOf(UnauthenticatedException.class);
    }
}

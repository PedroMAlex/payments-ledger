package io.github.pedromalex.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.BootstrapRefusedException;
import io.github.pedromalex.ledger.domain.BootstrapToken;
import io.github.pedromalex.ledger.domain.ClientRole;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class BootstrapAdminTest {

    private static final String TOKEN = "a3f1c9e07b2d4e6f8a0b1c2d3e4f5a6b7c8d9e0f";

    private final InMemoryClientRepository clients = new InMemoryClientRepository();
    private final BootstrapAdmin bootstrapAdmin =
            new BootstrapAdmin(Optional.of(BootstrapToken.of(TOKEN)), clients);

    @Test
    void theRightTokenCreatesTheAdministratorAndIssuesItsApiKey() {
        IssuedApiKey issued = bootstrapAdmin.bootstrap(TOKEN);

        assertThat(issued.client().role()).isEqualTo(ClientRole.ADMIN);
        assertThat(issued.client().apiKeyHash()).isEqualTo(issued.apiKey().hash());
        assertThat(clients.findById(issued.client().id())).contains(issued.client());
    }

    @Test
    void theTokenWorksOnlyOnce() {
        bootstrapAdmin.bootstrap(TOKEN);

        assertThatThrownBy(() -> bootstrapAdmin.bootstrap(TOKEN)).isInstanceOf(BootstrapRefusedException.class);
        assertThat(clients.size()).isEqualTo(1);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"wrong", "a3f1c9e07b2d4e6f8a0b1c2d3e4f5a6b7c8d9e0", "a3f1c9e07b2d4e6f8a0b1c2d3e4f5a6b7c8d9e0f0"})
    void aWrongTokenCreatesNothing(String presented) {
        assertThatThrownBy(() -> bootstrapAdmin.bootstrap(presented)).isInstanceOf(BootstrapRefusedException.class);
        assertThat(clients.size()).isZero();
    }

    @Test
    void withoutAConfiguredTokenThereIsNoBootstrap() {
        BootstrapAdmin unconfigured = new BootstrapAdmin(Optional.empty(), clients);

        assertThatThrownBy(() -> unconfigured.bootstrap(TOKEN)).isInstanceOf(BootstrapRefusedException.class);
        assertThat(clients.size()).isZero();
    }
}

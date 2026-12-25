package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.ApiKey;
import io.github.pedromalex.ledger.domain.BootstrapAlreadyUsedException;
import io.github.pedromalex.ledger.domain.BootstrapRefusedException;
import io.github.pedromalex.ledger.domain.BootstrapToken;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.ClientRepository;
import io.github.pedromalex.ledger.domain.ClientRole;
import java.util.Optional;

/** Creates the first administrator from the one-time bootstrap token (PRD #3, story 57). */
public class BootstrapAdmin {

    static final String ADMIN_NAME = "admin";

    private final Optional<BootstrapToken> token;
    private final ClientRepository clients;

    /** @param token empty when the operator configured none; every bootstrap is then refused */
    public BootstrapAdmin(Optional<BootstrapToken> token, ClientRepository clients) {
        this.token = token;
        this.clients = clients;
    }

    public IssuedApiKey bootstrap(String presentedToken) {
        if (token.isEmpty() || !token.get().matches(presentedToken)) {
            throw new BootstrapRefusedException();
        }
        ApiKey apiKey = ApiKey.generate();
        Client admin = new Client(ClientId.random(), ADMIN_NAME, ClientRole.ADMIN, apiKey.hash());
        try {
            clients.createBootstrapAdmin(admin);
        } catch (BootstrapAlreadyUsedException spent) {
            // Answered like a wrong token: nobody learns whether the token they hold was the right one.
            throw new BootstrapRefusedException();
        }
        return new IssuedApiKey(admin, apiKey);
    }
}

package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.ApiKeyHash;
import io.github.pedromalex.ledger.domain.BootstrapAlreadyUsedException;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.ClientRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Stands in for the database: clients by id, plus whether the bootstrap token was spent. */
class InMemoryClientRepository implements ClientRepository {

    private final Map<ClientId, Client> clients = new LinkedHashMap<>();
    private boolean bootstrapUsed;

    @Override
    public void create(Client client) {
        clients.put(client.id(), client);
    }

    @Override
    public void createBootstrapAdmin(Client admin) {
        if (bootstrapUsed) {
            throw new BootstrapAlreadyUsedException();
        }
        bootstrapUsed = true;
        create(admin);
    }

    @Override
    public Optional<Client> findById(ClientId id) {
        return Optional.ofNullable(clients.get(id));
    }

    @Override
    public void revoke(ClientId id) {
        Client client = clients.get(id);
        if (client != null && !client.isRevoked()) {
            clients.put(id, new Client(client.id(), client.name(), client.role(), client.apiKeyHash(), Instant.now()));
        }
    }

    @Override
    public Optional<Client> findByApiKeyHash(ApiKeyHash hash) {
        return clients.values().stream().filter(client -> client.apiKeyHash().equals(hash)).findFirst();
    }

    int size() {
        return clients.size();
    }
}

package io.github.pedromalex.ledger.domain;

import java.util.Optional;

/** Port to where clients and administrators are stored. */
public interface ClientRepository {

    void create(Client client);

    /**
     * Stores the first administrator and spends the bootstrap token, atomically: of two concurrent
     * calls, exactly one succeeds.
     *
     * @throws BootstrapAlreadyUsedException if the token was already spent; nothing is stored then
     */
    void createBootstrapAdmin(Client admin);

    Optional<Client> findById(ClientId id);

    /**
     * Revokes the client's key from now on. A key already revoked keeps the moment of its first revocation.
     */
    void revoke(ClientId id);

    /** The client whose API key has this hash, revoked or not. */
    Optional<Client> findByApiKeyHash(ApiKeyHash hash);
}

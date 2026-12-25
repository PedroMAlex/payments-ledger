package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.application.BootstrapAdmin;
import io.github.pedromalex.ledger.application.GetClient;
import io.github.pedromalex.ledger.application.IssuedApiKey;
import io.github.pedromalex.ledger.application.RegisterClient;
import io.github.pedromalex.ledger.application.RevokeApiKey;
import io.github.pedromalex.ledger.domain.BootstrapRefusedException;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.ClientNotFoundException;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The first administrator, and the client applications the administrator registers (PRD #3, stories 57 and 58), and revocation of their keys. */
@RestController
@RequestMapping("/v1/admin")
class ClientAdminController {

    private static final String CLIENTS_PATH = "/v1/admin/clients/";

    private final BootstrapAdmin bootstrapAdmin;
    private final RegisterClient registerClient;
    private final GetClient getClient;
    private final RevokeApiKey revokeApiKey;

    ClientAdminController(BootstrapAdmin bootstrapAdmin, RegisterClient registerClient, GetClient getClient,
                          RevokeApiKey revokeApiKey) {
        this.bootstrapAdmin = bootstrapAdmin;
        this.registerClient = registerClient;
        this.getClient = getClient;
        this.revokeApiKey = revokeApiKey;
    }

    // The bootstrap token travels as a bearer credential, like an API key, so it stays out of URLs and
    // access logs. It is no API key: it authenticates nothing but this route.
    @PostMapping("/bootstrap")
    ResponseEntity<IssuedApiKeyResponse> bootstrap(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        String presented = BearerCredentials.from(authorization).orElseThrow(BootstrapRefusedException::new);
        return issued(bootstrapAdmin.bootstrap(presented));
    }

    @PostMapping("/clients")
    ResponseEntity<IssuedApiKeyResponse> register(Client caller, @RequestBody RegisterClientRequest request) {
        return issued(registerClient.register(caller, request.name()));
    }

    // The id arrives as text so that a malformed one answers exactly like an unknown one.
    @GetMapping("/clients/{id}")
    ClientResponse get(Client caller, @PathVariable String id) {
        return ClientResponse.from(getClient.get(caller, parse(id)));
    }

    // Revoking twice answers like revoking once, so a retry after a lost answer is harmless.
    @PostMapping("/clients/{id}/revoke")
    ResponseEntity<Void> revoke(Client caller, @PathVariable String id) {
        revokeApiKey.revoke(caller, parse(id));
        return ResponseEntity.noContent().build();
    }

    // no-store keeps the only copy of the key out of every cache between here and the caller.
    private static ResponseEntity<IssuedApiKeyResponse> issued(IssuedApiKey issued) {
        return ResponseEntity.created(URI.create(CLIENTS_PATH + issued.client().id().value()))
                .cacheControl(CacheControl.noStore())
                .body(IssuedApiKeyResponse.from(issued));
    }

    private static ClientId parse(String id) {
        try {
            return new ClientId(UUID.fromString(id));
        } catch (IllegalArgumentException malformed) {
            throw new ClientNotFoundException();
        }
    }
}

package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.application.AuthenticateApiKey;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.UnauthenticatedException;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Gives a controller method that declares a {@link Client} parameter the caller, authenticated by the
 * API key in the {@code Authorization} header. A missing, malformed, unknown or revoked key fails the request
 * before the method runs.
 */
@Component
class AuthenticatedClientResolver implements HandlerMethodArgumentResolver {

    private final AuthenticateApiKey authenticateApiKey;

    AuthenticatedClientResolver(AuthenticateApiKey authenticateApiKey) {
        this.authenticateApiKey = authenticateApiKey;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == Client.class;
    }

    @Override
    public Client resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                                  NativeWebRequest request, WebDataBinderFactory binderFactory) {
        String presented = BearerCredentials.from(request.getHeader(HttpHeaders.AUTHORIZATION))
                .orElseThrow(UnauthenticatedException::new);
        return authenticateApiKey.authenticate(presented);
    }
}

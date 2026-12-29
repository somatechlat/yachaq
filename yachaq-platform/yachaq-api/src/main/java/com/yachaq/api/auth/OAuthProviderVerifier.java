package com.yachaq.api.auth;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.RemoteJWKSet;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.proc.ConfigurableJWTProcessor;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.MalformedURLException;
import java.net.URL;
import java.text.ParseException;
import java.util.Set;

/**
 * Verifies OAuth provider ID tokens on the server side.
 *
 * The client must send the raw ID token it got from Google or Apple.
 * This service checks the token signature against the provider's JWKS,
 * and checks issuer, audience and expiration. The identity (provider user id
 * and email) is taken from the verified claims, never from the request body.
 */
@Service
public class OAuthProviderVerifier {

    private final ProviderConfig google;
    private final ProviderConfig apple;

    public OAuthProviderVerifier(
            @Value("${yachaq.oauth.google.client-id:}") String googleClientId,
            @Value("${yachaq.oauth.google.issuer:https://accounts.google.com}") String googleIssuer,
            @Value("${yachaq.oauth.google.jwks-uri:https://www.googleapis.com/oauth2/v3/certs}") String googleJwksUri,
            @Value("${yachaq.oauth.apple.client-id:}") String appleClientId,
            @Value("${yachaq.oauth.apple.issuer:https://appleid.apple.com}") String appleIssuer,
            @Value("${yachaq.oauth.apple.jwks-uri:https://appleid.apple.com/auth/keys}") String appleJwksUri) {
        this.google = new ProviderConfig("google", googleClientId, googleIssuer, googleJwksUri);
        this.apple = new ProviderConfig("apple", appleClientId, appleIssuer, appleJwksUri);
    }

    public VerifiedIdentity verify(String provider, String idToken) {
        if (provider == null || idToken == null || idToken.isBlank()) {
            throw new InvalidOAuthTokenException("Provider and idToken are required");
        }

        ProviderConfig config = switch (provider.trim().toLowerCase()) {
            case "google" -> google;
            case "apple" -> apple;
            default -> throw new InvalidOAuthTokenException("Unsupported OAuth provider: " + provider);
        };

        if (config.clientId() == null || config.clientId().isBlank()) {
            throw new InvalidOAuthTokenException("OAuth provider is not configured: " + config.name());
        }

        try {
            ConfigurableJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
            JWKSource<SecurityContext> keySource = new RemoteJWKSet<>(new URL(config.jwksUri()));
            processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, keySource));

            JWTClaimsSet expected = new JWTClaimsSet.Builder()
                    .issuer(config.issuer())
                    .audience(config.clientId())
                    .build();
            processor.setJWTClaimsSetVerifier(new DefaultJWTClaimsVerifier<>(expected, Set.of("sub", "exp")));

            JWTClaimsSet claims = processor.process(com.nimbusds.jwt.SignedJWT.parse(idToken), null);

            String subject = claims.getSubject();
            if (subject == null || subject.isBlank()) {
                throw new InvalidOAuthTokenException("OAuth token has no subject");
            }

            String email = null;
            Object emailClaim = claims.getClaim("email");
            Object verifiedClaim = claims.getClaim("email_verified");
            boolean emailVerified = Boolean.TRUE.equals(verifiedClaim) || "true".equals(verifiedClaim);
            if (emailClaim instanceof String s && emailVerified) {
                email = s;
            }

            return new VerifiedIdentity(config.name(), subject, email);
        } catch (InvalidOAuthTokenException e) {
            throw e;
        } catch (MalformedURLException e) {
            throw new InvalidOAuthTokenException("Invalid JWKS URI for provider: " + config.name(), e);
        } catch (ParseException e) {
            throw new InvalidOAuthTokenException("Malformed OAuth token", e);
        } catch (Exception e) {
            throw new InvalidOAuthTokenException("OAuth token verification failed", e);
        }
    }

    private record ProviderConfig(String name, String clientId, String issuer, String jwksUri) {}

    public record VerifiedIdentity(String provider, String providerUserId, String email) {}

    public static class InvalidOAuthTokenException extends RuntimeException {
        public InvalidOAuthTokenException(String message) { super(message); }
        public InvalidOAuthTokenException(String message, Throwable cause) { super(message, cause); }
    }
}

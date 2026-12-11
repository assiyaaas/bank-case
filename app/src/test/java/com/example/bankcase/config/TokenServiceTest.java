package com.example.bankcase.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenServiceTest {

    private static final String ISSUER = "bank-case-management";

    private final SecretKey key = new SecretKeySpec(
            "test-secret-at-least-32-bytes-long-for-hs256".getBytes(UTF_8), "HmacSHA256");

    private final TokenService tokens = new TokenService(new NimbusJwtEncoder(new ImmutableSecret<>(key)), ISSUER);

    private JwtDecoder decoderFor(SecretKey secret, String issuer) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(secret).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
        return decoder;
    }

    private String officerToken() {
        return tokens.issue(UsernamePasswordAuthenticationToken.authenticated(
                "nargiz", null, List.of(new SimpleGrantedAuthority("ROLE_OFFICER"))));
    }

    @Test
    void issuedTokenCarriesUserRoleIssuerAndExpiry() {
        Jwt jwt = decoderFor(key, ISSUER).decode(officerToken());

        assertAll("claims",
                () -> assertEquals("nargiz", jwt.getSubject()),
                () -> assertEquals(List.of("OFFICER"), jwt.getClaimAsStringList("roles")),
                () -> assertEquals(ISSUER, jwt.getClaimAsString("iss")),
                () -> assertEquals("HS256", jwt.getHeaders().get("alg")),
                () -> assertTrue(jwt.getExpiresAt().isAfter(Instant.now())),
                () -> assertEquals(Duration.ofMinutes(15), Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())),
                () -> assertFalse(jwt.getClaims().containsKey("password")));
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        SecretKey other = new SecretKeySpec("another-secret-at-least-32-bytes-long-xx".getBytes(UTF_8), "HmacSHA256");

        assertThrows(JwtException.class, () -> decoderFor(other, ISSUER).decode(officerToken()));
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() {
        assertThrows(JwtException.class, () -> decoderFor(key, "helpdesk").decode(officerToken()));
    }
}

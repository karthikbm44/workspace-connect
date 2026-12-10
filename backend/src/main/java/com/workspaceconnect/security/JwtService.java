package com.workspaceconnect.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.workspaceconnect.config.AppProperties;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

/** Issues and validates HS256 session tokens (carried in an HttpOnly cookie). */
@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final String ISSUER = "https://workspace-connect.local";

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final AppProperties props;

    public JwtService(AppProperties props) {
        this.props = props;
        SecretKey key = resolveKey(props.jwt().secret());
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    }

    public String issue(Long userId, Instant now) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(userId))
                .issuedAt(now)
                .expiresAt(now.plus(props.jwt().ttl()))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /** @return the user id, or null if the token is invalid or expired */
    public Long validate(String token) {
        try {
            Jwt jwt = decoder.decode(token);
            if (!ISSUER.equals(jwt.getIssuer() == null ? null : jwt.getIssuer().toString())) {
                return null;
            }
            return Long.valueOf(jwt.getSubject());
        } catch (JwtException | NumberFormatException e) {
            return null;
        }
    }

    private static SecretKey resolveKey(String configured) {
        byte[] bytes;
        if (configured == null || configured.isBlank()) {
            log.warn("JWT_SECRET is not set; generated a random signing key. Sessions will not survive a restart.");
            bytes = new byte[48];
            new SecureRandom().nextBytes(bytes);
        } else {
            bytes = Base64.getDecoder().decode(configured.trim());
            if (bytes.length < 32) {
                throw new IllegalStateException("JWT secret must be at least 32 bytes (base64-encoded)");
            }
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }
}

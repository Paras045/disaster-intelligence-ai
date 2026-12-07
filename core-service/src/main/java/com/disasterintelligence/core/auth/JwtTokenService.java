package com.disasterintelligence.core.auth;

import com.disasterintelligence.core.user.UserAccount;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class JwtTokenService {

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final Duration accessTokenTtl;
    private final Duration refreshTokenTtl;

    public JwtTokenService(
            JwtEncoder encoder,
            @Qualifier("refreshJwtDecoder") JwtDecoder decoder,
            @Value("${security.jwt.access-token-ttl:PT15M}") Duration accessTokenTtl,
            @Value("${security.jwt.refresh-token-ttl:P7D}") Duration refreshTokenTtl
    ) {
        this.encoder = encoder;
        this.decoder = decoder;
        this.accessTokenTtl = accessTokenTtl;
        this.refreshTokenTtl = refreshTokenTtl;
    }

    public AuthResponse issueFor(UserAccount user) {
        Instant now = Instant.now();
        String accessToken = encode(user, now, accessTokenTtl, "access", null);
        String refreshToken = encode(
                user,
                now,
                refreshTokenTtl,
                "refresh",
                UUID.randomUUID().toString()
        );
        user.setRefreshTokenHash(hash(refreshToken));
        return new AuthResponse(
                accessToken,
                refreshToken,
                "Bearer",
                accessTokenTtl.toSeconds()
        );
    }

    public String refreshSubject(String refreshToken) {
        try {
            Jwt jwt = decoder.decode(refreshToken);
            if (!"refresh".equals(jwt.getClaimAsString("token_type"))
                    || jwt.getSubject() == null) {
                throw new InvalidRefreshTokenException();
            }
            return jwt.getSubject();
        } catch (JwtException exception) {
            throw new InvalidRefreshTokenException();
        }
    }

    public boolean matchesRefreshToken(UserAccount user, String refreshToken) {
        String storedHash = user.getRefreshTokenHash();
        if (storedHash == null) {
            return false;
        }
        return MessageDigest.isEqual(
                storedHash.getBytes(StandardCharsets.US_ASCII),
                hash(refreshToken).getBytes(StandardCharsets.US_ASCII)
        );
    }

    private String encode(
            UserAccount user,
            Instant now,
            Duration ttl,
            String tokenType,
            String tokenId
    ) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer("disaster-intelligence")
                .subject(user.getEmail())
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .claim("role", user.getRole().name())
                .claim("token_type", tokenType);
        if (tokenId != null) {
            claims.id(tokenId);
        }
        return encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                claims.build()
        )).getTokenValue();
    }

    private String hash(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256")
                            .digest(token.getBytes(StandardCharsets.UTF_8))
            );
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}

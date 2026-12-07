package ajudavcapi.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTCreationException;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;

import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.domain.enums.GroupRole;

@Service
public class TokenService {

    public record TokenClaims(String email, String name, GroupRole role) {}

    @Value("${api.security.token.secret}")
    private String secret;

    public String generateToken(UserEntity user) {
        try {
            Algorithm algorithm = Algorithm.HMAC256(secret);
            GroupRole role = user.getRole() != null ? user.getRole() : GroupRole.MEMBER;

            return JWT.create()
                    .withIssuer("ajudavc-api")
                    .withSubject(user.getEmail())
                    .withClaim("name", user.getName() != null ? user.getName() : user.getEmail())
                    .withClaim("role", role.name())
                    .withIssuedAt(Instant.now())
                    .withExpiresAt(Instant.now().plus(2, ChronoUnit.HOURS))
                    .sign(algorithm);

        } catch (JWTCreationException exception) {
            throw new RuntimeException("Erro ao gerar token JWT", exception);
        }
    }

    public TokenClaims parseToken(String token) {
        try {
            Algorithm algorithm = Algorithm.HMAC256(secret);
            DecodedJWT decoded = JWT.require(algorithm)
                    .withIssuer("ajudavc-api")
                    .build()
                    .verify(token);

            String email = decoded.getSubject();
            if (email == null || email.isBlank()) {
                return null;
            }

            String name = decoded.getClaim("name").asString();
            String roleClaim = decoded.getClaim("role").asString();

            GroupRole role = GroupRole.MEMBER;
            if (roleClaim != null && !roleClaim.isBlank()) {
                try {
                    role = GroupRole.valueOf(roleClaim);
                } catch (IllegalArgumentException ignored) {
                    role = GroupRole.MEMBER;
                }
            }

            return new TokenClaims(
                    email,
                    (name != null && !name.isBlank()) ? name : email,
                    role
            );

        } catch (JWTVerificationException exception) {
            return null;
        }
    }

    public String validateToken(String token) {
        TokenClaims claims = parseToken(token);
        return claims != null ? claims.email() : "";
    }
}
package ajudavcapi.config;

import java.io.IOException;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.service.TokenService;
import ajudavcapi.service.TokenService.TokenClaims;
import ajudavcapi.service.store.CareStore;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class SecurityFilter extends OncePerRequestFilter {

    private final TokenService tokenService;
    private final CareStore careStore;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String token = this.recoverToken(request);

        if (token != null) {
            try {
                TokenClaims claims = tokenService.parseToken(token);

                if (claims != null) {
                    UserEntity user = careStore.findUserByEmail(claims.email())
                            .orElseGet(() -> {
                                UserEntity fallback = new UserEntity();
                                fallback.setEmail(claims.email());
                                fallback.setName(claims.name());
                                fallback.setRole(claims.role());
                                fallback.setActive(true);
                                return fallback;
                            });

                    if (user.getName() == null || user.getName().isBlank()) {
                        user.setName(claims.name());
                    }
                    if (user.getRole() == null) {
                        user.setRole(claims.role());
                    }

                    var authentication = new UsernamePasswordAuthenticationToken(
                            user,
                            null,
                            user.getAuthorities()
                    );

                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            } catch (Exception e) {
                SecurityContextHolder.clearContext();
                logger.warn("Falha ao autenticar token JWT: " + e.getMessage());
            }
        }

        filterChain.doFilter(request, response);
    }

    private String recoverToken(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return null;
        }

        String token = authHeader.substring(7).trim();

        if (token.isEmpty()
                || token.equalsIgnoreCase("null")
                || token.equalsIgnoreCase("undefined")) {
            return null;
        }

        return token;
    }
}
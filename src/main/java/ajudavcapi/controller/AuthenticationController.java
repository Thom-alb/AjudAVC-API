package ajudavcapi.controller;

import java.net.URI;
import java.util.Collections;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;

import ajudavcapi.domain.dto.auth.AuthenticationDTO;
import ajudavcapi.domain.dto.auth.GoogleLoginDTO;
import ajudavcapi.domain.dto.auth.TokenResponseDTO;
import ajudavcapi.domain.dto.user.UserRequestDTO;
import ajudavcapi.domain.dto.user.UserResponseDTO;
import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.domain.enums.GroupRole;
import ajudavcapi.service.TokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@Tag(name = "Autenticação", description = "Autenticação local, cadastro e login com Google (modo stateless sem banco).")
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthenticationController {

    private final TokenService tokenService;

    @Value("${spring.security.oauth2.client.registration.google.client-id}")
    private String googleClientId;

    @GetMapping("/me")
    @Operation(summary = "Consultar usuário autenticado", description = "Retorna os dados do usuário identificado pelo token JWT.")
    public ResponseEntity<UserResponseDTO> getAuthenticatedUser(Authentication authentication) {
        if (authentication == null
                || !(authentication.getPrincipal() instanceof UserEntity usuario)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        return ResponseEntity.ok(new UserResponseDTO(usuario));
    }

    @Operation(summary = "Autenticar com e-mail e senha", description = "Emite um JWT para uso no cabeçalho Authorization: Bearer sem depender de banco de dados.", security = {})
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Operação concluída com sucesso"),
            @ApiResponse(responseCode = "400", description = "Parâmetros inválidos ou regra de negócio violada")
    })
    @PostMapping("/login")
    public ResponseEntity<TokenResponseDTO> login(@RequestBody @Valid AuthenticationDTO data) {
        String email = data.email().trim();
        String derivedName = email.contains("@") ? email.substring(0, email.indexOf('@')) : email;

        UserEntity user = new UserEntity();
        user.setEmail(email);
        user.setName(derivedName);
        user.setRole(GroupRole.MEMBER);
        user.setProvider("LOCAL");
        user.setActive(true);

        String token = tokenService.generateToken(user);
        return ResponseEntity.ok(new TokenResponseDTO(token));
    }

    @Operation(summary = "Cadastrar conta", description = "Retorna a representação do usuário em modo stateless sem persistir em banco.", security = {})
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Operação concluída com sucesso"),
            @ApiResponse(responseCode = "400", description = "Parâmetros inválidos ou regra de negócio violada")
    })
    @PostMapping("/register")
    public ResponseEntity<UserResponseDTO> register(
            @RequestBody @Valid UserRequestDTO data,
            UriComponentsBuilder uriBuilder) {

        UserEntity novoUsuario = new UserEntity();
        novoUsuario.setName(data.name().trim());
        novoUsuario.setEmail(data.email().trim());
        novoUsuario.setRole(GroupRole.MEMBER);
        novoUsuario.setProvider("LOCAL");
        novoUsuario.setActive(true);

        URI uri = uriBuilder.path("/auth/me").build().toUri();
        return ResponseEntity.created(uri).body(new UserResponseDTO(novoUsuario));
    }

    @Operation(summary = "Autenticar com Google", description = "Valida o ID token emitido pelo Google e retorna um JWT sem depender de banco.", security = {})
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Operação concluída com sucesso"),
            @ApiResponse(responseCode = "401", description = "Token inválido do Google"),
            @ApiResponse(responseCode = "500", description = "Erro na autenticação com o Google")
    })
    @PostMapping("/google")
    public ResponseEntity<?> loginWithGoogle(@RequestBody @Valid GoogleLoginDTO data) {
        try {
            GoogleIdTokenVerifier verifier = new GoogleIdTokenVerifier.Builder(
                    new NetHttpTransport(),
                    new GsonFactory())
                    .setAudience(Collections.singletonList(googleClientId))
                    .build();

            GoogleIdToken idToken = verifier.verify(data.idToken());

            if (idToken == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Token inválido do Google.");
            }

            GoogleIdToken.Payload payload = idToken.getPayload();
            String email = payload.getEmail();
            String name = (String) payload.get("name");

            UserEntity usuario = new UserEntity();
            usuario.setEmail(email);
            usuario.setName((name != null && !name.isBlank()) ? name : email);
            usuario.setRole(GroupRole.MEMBER);
            usuario.setProvider("GOOGLE");
            usuario.setActive(true);

            String token = tokenService.generateToken(usuario);
            return ResponseEntity.ok(new TokenResponseDTO(token));

        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Erro na autenticação com o Google.");
        }
    }
}
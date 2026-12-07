package ajudavcapi.service;

import java.util.List;
import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import ajudavcapi.domain.dto.user.UserRequestDTO;
import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.service.store.CareStore;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class UserService {

    private final CareStore careStore;
    private final PasswordEncoder passwordEncoder;

    public List<UserEntity> listarUsuarios() {
        return careStore.findAllUsers();
    }

    public UserEntity buscarPorId(Long id) {
        return careStore.findUserById(id)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Usuário não encontrado para o ID: " + id));
    }

    public UserEntity adicionarUsuario(UserRequestDTO user) {
        if (user.email() != null && careStore.findUserByEmail(user.email()).isPresent()) {
            throw new IllegalArgumentException(
                    "Este e-mail já está cadastrado.");
        }

        UserEntity u = new UserEntity();
        u.setName(user.name());
        u.setEmail(user.email());

        if (user.password() == null || user.password().isBlank()) {
            u.setPassword(null);
            u.setProvider("GOOGLE");
        } else {
            u.setPassword(passwordEncoder.encode(user.password()));
            u.setProvider("LOCAL");
        }

        return careStore.ensureUser(u);
    }

    public UserEntity atualizarUsuario(Long id, UserRequestDTO dto) {
        UserEntity user = buscarPorId(id);

        if (dto.email() != null
                && !dto.email().equalsIgnoreCase(user.getEmail())
                && careStore.findUserByEmail(dto.email()).isPresent()) {
            throw new IllegalArgumentException(
                    "Este e-mail já está em uso.");
        }

        String oldEmail = user.getEmail();

        user.setName(dto.name());
        user.setEmail(dto.email());

        if (oldEmail != null && dto.email() != null && !oldEmail.equalsIgnoreCase(dto.email())) {
            careStore.removeUserByEmail(oldEmail);
        }

        return careStore.ensureUser(user);
    }

    public UserEntity salvarUsuario(UserEntity user) {
        return careStore.ensureUser(user);
    }

    public Optional<UserEntity> buscarPorEmail(String email) {
        return careStore.findUserByEmail(email);
    }

    public void deletarUsuario(Long id) {
        UserEntity user = buscarPorId(id);
        careStore.removeUserByEmail(user.getEmail());
    }
}
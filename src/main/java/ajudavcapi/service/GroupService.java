package ajudavcapi.service;

import java.security.SecureRandom;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import ajudavcapi.domain.dto.group.CreateGroupDTO;
import ajudavcapi.domain.dto.group.GroupResponseDTO;
import ajudavcapi.domain.dto.group.JoinGroupDTO;
import ajudavcapi.domain.dto.group.UpdateGroupDTO;
import ajudavcapi.domain.entity.GroupEntity;
import ajudavcapi.domain.entity.GroupMemberEntity;
import ajudavcapi.domain.entity.PatientEntity;
import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.domain.enums.GroupRole;
import ajudavcapi.domain.mapper.PatientMapper;
import ajudavcapi.exception.ConflictException;
import ajudavcapi.exception.GroupNotFoundException;
import ajudavcapi.service.store.CareStore;

@Service
public class GroupService {

    private final CareStore careStore;

    private static final String CHARACTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    public GroupService(CareStore careStore) {
        this.careStore = careStore;
    }

    public GroupResponseDTO createGroup(CreateGroupDTO dto, UserEntity leader) {
        if (leader == null || leader.getEmail() == null || leader.getEmail().isBlank()) {
            throw new IllegalArgumentException("Usuário autenticado não identificado.");
        }

        UserEntity managedLeader = careStore.ensureUser(leader);

        if (careStore.findGroupByUser(managedLeader).isPresent()) {
            throw new ConflictException("O usuário já está associado a um grupo.");
        }

        String inviteCode = generateInviteCode();

        GroupEntity group = new GroupEntity();
        group.setName(dto.name().trim());
        group.setLeader(managedLeader);
        group.setInviteCode(inviteCode);

        PatientEntity patient = resolveInitialPatient(dto, managedLeader);
        if (patient != null) {
            group.setPatient(patient);
        }

        GroupMemberEntity leaderMember = new GroupMemberEntity();
        leaderMember.setUser(managedLeader);
        leaderMember.setRole(GroupRole.LEADER);
        group.addMember(leaderMember);

        GroupEntity savedGroup = careStore.saveGroup(group);
        managedLeader.setGroup(savedGroup);

        return new GroupResponseDTO(savedGroup);
    }

    public GroupResponseDTO updateGroup(Long id, UpdateGroupDTO dto, UserEntity user) {
        if (user == null || user.getEmail() == null || user.getEmail().isBlank()) {
            throw new IllegalArgumentException("Usuário autenticado não identificado.");
        }

        if (dto == null || dto.name() == null || dto.name().isBlank()) {
            throw new IllegalArgumentException("O nome do grupo é obrigatório.");
        }

        GroupEntity group = careStore.findGroupById(id)
                .orElseThrow(() -> new GroupNotFoundException(
                        "Grupo não encontrado para o ID especificado."));

        if (!isSameUser(group.getLeader(), user)) {
            throw new AccessDeniedException("Apenas o líder pode alterar o nome do grupo.");
        }

        group.setName(dto.name().trim());

        GroupEntity savedGroup = careStore.saveGroup(group);

        return new GroupResponseDTO(savedGroup);
    }

    public GroupResponseDTO joinGroup(JoinGroupDTO dto, UserEntity user) {
        if (user == null || user.getEmail() == null || user.getEmail().isBlank()) {
            throw new IllegalArgumentException("Usuário autenticado não identificado.");
        }

        UserEntity managedUser = careStore.ensureUser(user);

        if (careStore.findGroupByUser(managedUser).isPresent()) {
            throw new ConflictException("O usuário já está associado a um grupo.");
        }

        String inviteCode = dto.inviteCode().trim().toUpperCase();

        GroupEntity group = careStore.findGroupByInviteCode(inviteCode)
                .orElseThrow(() -> new GroupNotFoundException(
                        "Código de convite inválido ou grupo não encontrado."));

        boolean alreadyMember = careStore.getMembersOfGroup(group.getId()).stream()
                .anyMatch(member -> isSameUser(member.getUser(), managedUser));

        if (alreadyMember) {
            throw new ConflictException("O usuário já faz parte deste grupo.");
        }

        GroupMemberEntity newMember = new GroupMemberEntity();
        newMember.setUser(managedUser);
        newMember.setRole(GroupRole.MEMBER);

        group.addMember(newMember);

        GroupEntity savedGroup = careStore.saveGroup(group);
        managedUser.setGroup(savedGroup);

        return new GroupResponseDTO(savedGroup);
    }

    public GroupResponseDTO transferLeadership(Long groupId, Long targetUserId, UserEntity currentUser) {
        if (currentUser == null || currentUser.getEmail() == null || currentUser.getEmail().isBlank()) {
            throw new IllegalArgumentException("Usuário autenticado não identificado.");
        }

        if (targetUserId == null) {
            throw new IllegalArgumentException("O ID do novo líder é obrigatório.");
        }

        GroupEntity group = careStore.findGroupById(groupId)
                .orElseThrow(() -> new GroupNotFoundException(
                        "Grupo não encontrado para o ID especificado."));

        if (!isSameUser(group.getLeader(), currentUser)) {
            throw new AccessDeniedException("Apenas o líder atual pode transferir a liderança do grupo.");
        }

        if (group.getLeader() != null && targetUserId.equals(group.getLeader().getId())) {
            throw new ConflictException("Este membro já é o líder atual do grupo.");
        }

        GroupMemberEntity targetMember = careStore.getMembersOfGroup(group.getId()).stream()
                .filter(m -> m.getUser() != null && targetUserId.equals(m.getUser().getId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "O usuário informado não é membro deste grupo."));

        UserEntity newLeader = targetMember.getUser();
        UserEntity previousLeader = group.getLeader();

        for (GroupMemberEntity member : group.getMembers()) {
            if (isSameUser(member.getUser(), newLeader)) {
                member.setRole(GroupRole.LEADER);
            } else if (isSameUser(member.getUser(), previousLeader)) {
                member.setRole(GroupRole.MEMBER);
            }
        }

        group.setLeader(newLeader);
        GroupEntity savedGroup = careStore.saveGroup(group);

        return new GroupResponseDTO(savedGroup);
    }

    public GroupResponseDTO linkPatientUser(Long groupId, Long targetUserId, UserEntity currentUser) {
        if (currentUser == null || currentUser.getEmail() == null || currentUser.getEmail().isBlank()) {
            throw new IllegalArgumentException("Usuário autenticado não identificado.");
        }

        if (targetUserId == null) {
            throw new IllegalArgumentException("O ID do usuário do paciente é obrigatório.");
        }

        GroupEntity group = careStore.findGroupById(groupId)
                .orElseThrow(() -> new GroupNotFoundException(
                        "Grupo não encontrado para o ID especificado."));

        if (!isSameUser(group.getLeader(), currentUser)) {
            throw new AccessDeniedException("Apenas o líder pode vincular a conta do paciente.");
        }

        PatientEntity patient = group.getPatient();
        if (patient == null) {
            throw new IllegalArgumentException("Este grupo ainda não possui um perfil de paciente cadastrado.");
        }

        if (patient.getUser() != null && !targetUserId.equals(patient.getUser().getId())) {
            throw new ConflictException("Este grupo já possui um usuário vinculado ao paciente.");
        }

        GroupMemberEntity targetMember = careStore.getMembersOfGroup(group.getId()).stream()
                .filter(m -> m.getUser() != null && targetUserId.equals(m.getUser().getId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "O usuário deve primeiro entrar no grupo antes de ser vinculado como paciente."));

        patient.setUser(targetMember.getUser());
        GroupEntity savedGroup = careStore.saveGroup(group);

        return new GroupResponseDTO(savedGroup);
    }

    public GroupResponseDTO getMyGroup(UserEntity user) {
        if (user == null || user.getEmail() == null || user.getEmail().isBlank()) {
            throw new IllegalArgumentException("Usuário autenticado não identificado.");
        }

        GroupEntity group = careStore.findGroupByUser(user)
                .orElseThrow(() -> new GroupNotFoundException(
                        "O usuário não pertence a nenhum grupo de cuidado."));

        return new GroupResponseDTO(group);
    }

    public GroupResponseDTO getGroupById(Long id, UserEntity user) {
        if (user == null || user.getEmail() == null || user.getEmail().isBlank()) {
            throw new IllegalArgumentException("Usuário autenticado não identificado.");
        }

        GroupEntity group = careStore.findGroupById(id)
                .orElseThrow(() -> new GroupNotFoundException(
                        "Grupo não encontrado para o ID especificado."));

        boolean isLeader = isSameUser(group.getLeader(), user);
        boolean isMember = careStore.getMembersOfGroup(group.getId()).stream()
                .anyMatch(member -> isSameUser(member.getUser(), user));

        if (!isLeader && !isMember) {
            throw new AccessDeniedException("Você não possui acesso a este grupo.");
        }

        return new GroupResponseDTO(group);
    }

    private PatientEntity resolveInitialPatient(CreateGroupDTO dto, UserEntity managedLeader) {
        boolean selfPatient = dto.isSelfPatient();

        if (dto.patient() != null) {
            PatientEntity patient = PatientMapper.toEntity(dto.patient());
            if (selfPatient) {
                if (patient.getName() == null || patient.getName().isBlank()) {
                    patient.setName(managedLeader.getName());
                }
                patient.setUser(managedLeader);
            }
            return patient;
        }

        if (selfPatient) {
            PatientEntity patient = new PatientEntity();
            patient.setName(managedLeader.getName());
            patient.setUser(managedLeader);
            return patient;
        }

        return null;
    }

    private String generateInviteCode() {
        String code;

        do {
            StringBuilder sb = new StringBuilder(6);
            for (int i = 0; i < 6; i++) {
                sb.append(CHARACTERS.charAt(RANDOM.nextInt(CHARACTERS.length())));
            }
            code = sb.toString();
        } while (careStore.existsGroupByInviteCode(code));

        return code;
    }

    private boolean isSameUser(UserEntity first, UserEntity second) {
        if (first == null || second == null) {
            return false;
        }
        if (first.getEmail() != null && second.getEmail() != null) {
            return first.getEmail().trim().equalsIgnoreCase(second.getEmail().trim());
        }
        return first.getId() != null && first.getId().equals(second.getId());
    }
}
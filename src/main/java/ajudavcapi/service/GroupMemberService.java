package ajudavcapi.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import ajudavcapi.domain.dto.groupmember.GroupMemberResponseDTO;
import ajudavcapi.domain.dto.groupmember.UpdateGroupMemberPermissionsDTO;
import ajudavcapi.domain.dto.groupmember.UpdateGroupMemberRoleDTO;
import ajudavcapi.domain.entity.GroupEntity;
import ajudavcapi.domain.entity.GroupMemberEntity;
import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.domain.enums.GroupRole;
import ajudavcapi.domain.enums.GroupStatus;
import ajudavcapi.exception.ConflictException;
import ajudavcapi.exception.GroupNotFoundException;
import ajudavcapi.service.store.CareStore;

@Service
public class GroupMemberService {

    private final CareStore careStore;
    private final ActivityLogService activityLogService;

    public GroupMemberService(
            CareStore careStore,
            ActivityLogService activityLogService) {
        this.careStore = careStore;
        this.activityLogService = activityLogService;
    }

    public GroupMemberEntity addMemberToGroup(
            GroupEntity group,
            UserEntity user,
            GroupRole role) {

        if (group == null || group.getId() == null
                || user == null || (user.getId() == null && (user.getEmail() == null || user.getEmail().isBlank()))) {
            throw new IllegalArgumentException("Grupo e usuário devem estar identificados.");
        }

        if (role == null) {
            throw new IllegalArgumentException("O papel do integrante é obrigatório.");
        }

        if (role == GroupRole.LEADER) {
            throw new IllegalArgumentException("A liderança deve ser atribuída por meio da transferência específica.");
        }

        GroupEntity managedGroup = careStore.findGroupById(group.getId())
                .orElseThrow(() -> new GroupNotFoundException("Grupo não encontrado."));

        ensureGroupActive(managedGroup);

        UserEntity managedUser = careStore.ensureUser(user);

        if (careStore.findGroupByUser(managedUser).isPresent() || managedUser.getGroup() != null) {
            throw new ConflictException("O usuário já está associado a outro grupo.");
        }

        GroupMemberEntity member = new GroupMemberEntity();
        member.setUser(managedUser);
        member.setRole(role);
        member.setJoinedAt(LocalDateTime.now());

        managedGroup.addMember(member);
        managedUser.setGroup(managedGroup);

        GroupMemberEntity savedMember = careStore.saveMember(managedGroup.getId(), member);
        careStore.saveGroup(managedGroup);

        return savedMember;
    }

    public List<GroupMemberResponseDTO> getGroupMembers(UserEntity userLogado) {
        GroupEntity group = getUserGroup(userLogado);

        return careStore.getMembersOfGroup(group.getId()).stream()
                .map(this::mapToDTO)
                .toList();
    }

    public GroupMemberResponseDTO updateMemberRole(
            Long memberId,
            UpdateGroupMemberRoleDTO dto,
            UserEntity userLogado) {

        GroupEntity group = getUserGroup(userLogado);
        ensureGroupActive(group);
        ensureLeader(group, userLogado);

        GroupMemberEntity member = getMemberInGroup(memberId, group);

        if (member.getRole() == GroupRole.LEADER) {
            throw new ConflictException("Não é permitido alterar o papel do líder atual.");
        }

        if (dto.role() == null || dto.role() == GroupRole.LEADER) {
            throw new IllegalArgumentException("A transferência de liderança deve ser realizada por uma operação específica.");
        }

        member.setRole(dto.role());

        GroupMemberEntity updatedMember = careStore.saveMember(group.getId(), member);
        careStore.saveGroup(group);

        activityLogService.createSystemLog(
                userLogado,
                group,
                "Função atualizada: " + member.getUser().getName(),
                "A função do integrante foi alterada para " + dto.role() + ".",
                "ROLE_UPDATE",
                "AUDIT");

        return mapToDTO(updatedMember);
    }

    public GroupMemberResponseDTO transferLeadership(
            Long memberId,
            UserEntity userLogado) {

        GroupEntity group = getUserGroup(userLogado);
        ensureGroupActive(group);
        ensureLeader(group, userLogado);

        GroupMemberEntity newLeader = getMemberInGroup(memberId, group);

        if (isSameUser(newLeader.getUser(), userLogado)) {
            throw new ConflictException("Você já é o líder deste grupo.");
        }

        if (newLeader.getRole() == GroupRole.LEADER) {
            throw new ConflictException("Este integrante já é o líder do grupo.");
        }

        GroupMemberEntity currentLeader = careStore.getMembersOfGroup(group.getId()).stream()
                .filter(m -> isSameUser(m.getUser(), userLogado))
                .findFirst()
                .orElseThrow(() -> new ConflictException("O registro de liderança atual não foi encontrado."));

        if (currentLeader.getRole() != GroupRole.LEADER) {
            throw new ConflictException("O papel do líder atual está inconsistente.");
        }

        UserEntity managedNewLeader = careStore.ensureUser(newLeader.getUser());

        currentLeader.setRole(GroupRole.MEMBER);
        currentLeader.setCanEditRoutine(false);
        currentLeader.setCanEditProgress(false);

        newLeader.setUser(managedNewLeader);
        newLeader.setRole(GroupRole.LEADER);
        newLeader.setCanEditRoutine(true);
        newLeader.setCanEditProgress(true);

        group.setLeader(managedNewLeader);

        careStore.saveMember(group.getId(), currentLeader);
        careStore.saveMember(group.getId(), newLeader);
        careStore.saveGroup(group);

        activityLogService.createSystemLog(
                userLogado,
                group,
                "Liderança transferida: " + managedNewLeader.getName(),
                "A liderança do grupo foi transferida de "
                        + userLogado.getName()
                        + " para "
                        + managedNewLeader.getName()
                        + ".",
                "LEADERSHIP_TRANSFER",
                "AUDIT");

        return mapToDTO(newLeader);
    }

    public GroupMemberResponseDTO updateMemberPermissions(
            Long memberId,
            UpdateGroupMemberPermissionsDTO dto,
            UserEntity userLogado) {

        GroupEntity group = getUserGroup(userLogado);
        ensureGroupActive(group);
        ensureLeader(group, userLogado);

        GroupMemberEntity member = getMemberInGroup(memberId, group);

        if (member.getRole() == GroupRole.LEADER) {
            throw new ConflictException("As permissões do líder não podem ser alteradas por este endpoint.");
        }

        member.setCanEditRoutine(Boolean.TRUE.equals(dto.canEditRoutine()));
        member.setCanEditProgress(Boolean.TRUE.equals(dto.canEditProgress()));

        GroupMemberEntity updated = careStore.saveMember(group.getId(), member);
        careStore.saveGroup(group);

        activityLogService.createSystemLog(
                userLogado,
                group,
                "Permissões atualizadas: " + member.getUser().getName(),
                "Permissões de rotina="
                        + member.isCanEditRoutine()
                        + ", progresso="
                        + member.isCanEditProgress()
                        + " para " + member.getUser().getName() + ".",
                "PERMISSIONS",
                "AUDIT");

        return mapToDTO(updated);
    }

    public void removeMember(Long memberId, UserEntity userLogado) {
        GroupEntity group = getUserGroup(userLogado);
        ensureGroupActive(group);

        GroupMemberEntity member = getMemberInGroup(memberId, group);

        boolean isLeader = isSameUser(group.getLeader(), userLogado);
        boolean isSelf = isSameUser(member.getUser(), userLogado);

        if (!isLeader && !isSelf) {
            throw new AccessDeniedException("Você não tem permissão para remover este integrante.");
        }

        boolean isOfficialLeader = isSameUser(group.getLeader(), member.getUser());
        if (isOfficialLeader || member.getRole() == GroupRole.LEADER) {
            throw new ConflictException("O líder não pode ser removido sem transferir a liderança.");
        }

        UserEntity managedUser = careStore.ensureUser(member.getUser());

        activityLogService.createSystemLog(
                userLogado,
                group,
                "Integrante removido: " + managedUser.getName(),
                "O integrante saiu ou foi removido do grupo de cuidado.",
                "MEMBER_REMOVAL",
                "AUDIT");

        managedUser.setGroup(null);
        group.removeMember(member);
        careStore.removeMember(group.getId(), member.getId());
        careStore.saveGroup(group);
    }

    private void ensureGroupActive(GroupEntity group) {
        if (group == null || group.getStatus() == GroupStatus.ARCHIVED) {
            throw new ConflictException("Este grupo está arquivado e permite somente consultas.");
        }
    }

    private GroupEntity getUserGroup(UserEntity user) {
        if (user == null || ((user.getEmail() == null || user.getEmail().isBlank()) && user.getId() == null)) {
            throw new IllegalArgumentException("Usuário autenticado não identificado.");
        }

        return careStore.findGroupByUser(user)
                .orElseThrow(() -> new GroupNotFoundException("O usuário não pertence a nenhum grupo de cuidado."));
    }

    private GroupMemberEntity getMemberInGroup(Long memberId, GroupEntity group) {
        GroupMemberEntity member = careStore.getMembersOfGroup(group.getId()).stream()
                .filter(m -> memberId != null && memberId.equals(m.getId()))
                .findFirst()
                .orElseThrow(() -> new GroupNotFoundException("Membro do grupo não encontrado."));

        if (member.getGroup() == null || !member.getGroup().getId().equals(group.getId())) {
            throw new AccessDeniedException("Este integrante pertence a outro grupo.");
        }

        return member;
    }

    private void ensureLeader(GroupEntity group, UserEntity user) {
        if (!isSameUser(group.getLeader(), user)) {
            throw new AccessDeniedException("Apenas o líder do grupo pode realizar esta operação.");
        }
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

    private GroupMemberResponseDTO mapToDTO(GroupMemberEntity entity) {
        UserEntity u = careStore.ensureUser(entity.getUser());
        return new GroupMemberResponseDTO(
                entity.getId(),
                u.getId(),
                u.getName(),
                u.getEmail(),
                entity.getRole(),
                entity.getJoinedAt(),
                entity.isCanEditRoutine(),
                entity.isCanEditProgress());
    }
}
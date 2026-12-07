package ajudavcapi.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import ajudavcapi.domain.dto.activitylog.ActivityLogResponseDTO;
import ajudavcapi.domain.dto.activitylog.CreateActivityLogDTO;
import ajudavcapi.domain.entity.ActivityLogEntity;
import ajudavcapi.domain.entity.GroupEntity;
import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.domain.enums.GroupStatus;
import ajudavcapi.exception.ConflictException;
import ajudavcapi.service.store.CareStore;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ActivityLogService {

    private final CareStore careStore;

    public ActivityLogResponseDTO createLog(
            CreateActivityLogDTO dto,
            UserEntity userLogado) {

        UserEntity managedUser = requireAndEnsureUser(userLogado);
        GroupEntity group = getUserGroup(managedUser);
        ensureGroupActive(group);

        ActivityLogEntity log = new ActivityLogEntity();
        log.setTitle(dto.title());
        log.setDescription(dto.description());
        log.setActivityDate(dto.activityDate());
        log.setCategory(dto.category());
        log.setUser(managedUser);
        log.setGroup(group);
        log.setCreatedAt(LocalDateTime.now());

        if (dto.status() != null && !dto.status().isBlank()) {
            log.setStatus(dto.status().toUpperCase());
        } else {
            log.setStatus("RECORDED");
        }

        ActivityLogEntity savedLog = careStore.saveLog(group.getId(), log);

        return mapToDTO(savedLog);
    }

    public void createSystemLog(
            UserEntity user,
            GroupEntity group,
            String title,
            String description,
            String action,
            String category) {

        ensureGroupActive(group);

        UserEntity managedUser = user != null ? careStore.ensureUser(user) : null;

        ActivityLogEntity log = new ActivityLogEntity();
        log.setTitle(title);
        log.setDescription(description);
        log.setActivityDate(LocalDateTime.now());

        log.setStatus(
                action == null || action.isBlank()
                        ? "RECORDED"
                        : action.toUpperCase());

        log.setCategory(
                category == null || category.isBlank()
                        ? "AUDIT"
                        : category.toUpperCase());

        log.setUser(managedUser);
        log.setGroup(group);
        log.setCreatedAt(LocalDateTime.now());

        careStore.saveLog(group.getId(), log);
    }

    public List<ActivityLogResponseDTO> getMyLogs(UserEntity userLogado) {
        UserEntity managedUser = requireAndEnsureUser(userLogado);
        GroupEntity group = getUserGroup(managedUser);

        return careStore.getLogsByGroup(group.getId()).stream()
                .filter(log -> isSameUser(log.getUser(), managedUser))
                .sorted((a, b) -> {
                    LocalDateTime da = a.getCreatedAt() != null ? a.getCreatedAt() : a.getActivityDate();
                    LocalDateTime db = b.getCreatedAt() != null ? b.getCreatedAt() : b.getActivityDate();
                    if (da == null && db == null) return 0;
                    if (da == null) return 1;
                    if (db == null) return -1;
                    return db.compareTo(da);
                })
                .map(this::mapToDTO)
                .toList();
    }

    public List<ActivityLogResponseDTO> getGroupLogs(UserEntity userLogado) {
        UserEntity managedUser = requireAndEnsureUser(userLogado);
        GroupEntity group = getUserGroup(managedUser);

        return careStore.getLogsByGroup(group.getId()).stream()
                .map(this::mapToDTO)
                .toList();
    }

    public ActivityLogResponseDTO updateStatus(
            Long logId,
            String newStatus,
            UserEntity userLogado) {

        UserEntity managedUser = requireAndEnsureUser(userLogado);
        GroupEntity group = getUserGroup(managedUser);
        ensureGroupActive(group);

        ActivityLogEntity log = findLogInGroup(logId, group);

        requireOwnershipOrLeader(log, group, managedUser);
        requireNotAudit(log);

        if (newStatus == null || newStatus.isBlank()) {
            throw new IllegalArgumentException("O novo status é obrigatório.");
        }

        log.setStatus(newStatus.trim().toUpperCase());

        ActivityLogEntity updatedLog = careStore.saveLog(group.getId(), log);

        return mapToDTO(updatedLog);
    }

    public void deleteLog(
            Long logId,
            UserEntity userLogado) {

        UserEntity managedUser = requireAndEnsureUser(userLogado);
        GroupEntity group = getUserGroup(managedUser);
        ensureGroupActive(group);

        ActivityLogEntity log = findLogInGroup(logId, group);

        requireOwnershipOrLeader(log, group, managedUser);
        requireNotAudit(log);

        careStore.deleteLog(group.getId(), log.getId());
    }

    private void ensureGroupActive(GroupEntity group) {
        if (group == null
                || group.getStatus() == GroupStatus.ARCHIVED) {

            throw new ConflictException(
                    "Este grupo está arquivado e permite somente consultas.");
        }
    }

    private ActivityLogEntity findLogInGroup(
            Long logId,
            GroupEntity group) {

        ActivityLogEntity log = careStore.findLogById(group.getId(), logId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Atividade não encontrada."));

        if (log.getGroup() == null
                || !log.getGroup().getId().equals(group.getId())) {

            throw new AccessDeniedException(
                    "Você não possui acesso a este registro.");
        }

        return log;
    }

    private void requireOwnershipOrLeader(
            ActivityLogEntity log,
            GroupEntity group,
            UserEntity user) {

        boolean isLeader = group.getLeader() != null
                && isSameUser(group.getLeader(), user);

        boolean isOwner = log.getUser() != null
                && isSameUser(log.getUser(), user);

        if (!isLeader && !isOwner) {
            throw new AccessDeniedException(
                    "Você só pode alterar ou excluir seus próprios registros.");
        }
    }

    private void requireNotAudit(ActivityLogEntity log) {
        if ("AUDIT".equalsIgnoreCase(log.getCategory())) {
            throw new AccessDeniedException(
                    "Registros de auditoria não podem ser alterados ou excluídos.");
        }
    }

    private GroupEntity getUserGroup(UserEntity user) {
        if (user == null || ((user.getEmail() == null || user.getEmail().isBlank()) && user.getId() == null)) {
            throw new AccessDeniedException("Usuário autenticado não encontrado.");
        }

        return careStore.findGroupByUser(user)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Usuário não possui nenhum grupo associado."));
    }

    private UserEntity requireAndEnsureUser(UserEntity userLogado) {
        if (userLogado == null || ((userLogado.getEmail() == null || userLogado.getEmail().isBlank()) && userLogado.getId() == null)) {
            throw new AccessDeniedException("Usuário autenticado não encontrado.");
        }
        return careStore.ensureUser(userLogado);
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

    private ActivityLogResponseDTO mapToDTO(ActivityLogEntity entity) {
        Long groupId = entity.getGroup() != null ? entity.getGroup().getId() : null;
        return new ActivityLogResponseDTO(
                entity.getId(),
                entity.getTitle(),
                entity.getDescription(),
                entity.getActivityDate(),
                entity.getStatus(),
                entity.getCategory(),
                entity.getCreatedAt(),
                entity.getUser() != null
                        ? entity.getUser().getName()
                        : "Sistema",
                groupId);
    }
}
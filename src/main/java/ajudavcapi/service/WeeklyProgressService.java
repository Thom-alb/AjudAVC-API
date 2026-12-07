package ajudavcapi.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import ajudavcapi.domain.dto.weeklyProgress.CreateWeeklyProgressDTO;
import ajudavcapi.domain.dto.weeklyProgress.WeeklyProgressResponseDTO;
import ajudavcapi.domain.entity.CalendarEventEntity;
import ajudavcapi.domain.entity.GroupEntity;
import ajudavcapi.domain.entity.GroupMemberEntity;
import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.domain.entity.WeeklyProgressEntity;
import ajudavcapi.domain.enums.GroupRole;
import ajudavcapi.domain.enums.GroupStatus;
import ajudavcapi.domain.mapper.WeeklyProgressMapper;
import ajudavcapi.exception.ConflictException;
import ajudavcapi.exception.ResourceNotFoundException;
import ajudavcapi.service.store.CareStore;

@Service
public class WeeklyProgressService {

    private final CareStore careStore;
    private final WeeklyProgressMapper weeklyProgressMapper;
    private final ActivityLogService activityLogService;

    public WeeklyProgressService(
            CareStore careStore,
            WeeklyProgressMapper weeklyProgressMapper,
            ActivityLogService activityLogService) {

        this.careStore = careStore;
        this.weeklyProgressMapper = weeklyProgressMapper;
        this.activityLogService = activityLogService;
    }

    public WeeklyProgressResponseDTO createProgress(
            CreateWeeklyProgressDTO dto,
            UserEntity userLogado) {

        UserEntity managedUser = requireAndEnsureUser(userLogado);
        GroupEntity group = getUserGroup(managedUser);
        ensureGroupActive(group);
        requireProgressPermission(group, managedUser);

        LocalDate referenceDate = LocalDate.now();
        int month = referenceDate.getMonthValue();
        int year = referenceDate.getYear();

        // Semana 1: dias 01 a 07
        // Semana 2: dias 08 a 14
        // Semana 3: dias 15 a 21
        // Semana 4: dias 22 até o final do mês
        int weekOfMonth = Math.min(
                ((referenceDate.getDayOfMonth() - 1) / 7) + 1,
                4
        );

        WeeklyProgressEntity entity = careStore.getWeeklyProgressByGroup(group.getId()).stream()
                .filter(p -> Integer.valueOf(year).equals(p.getYear())
                        && Integer.valueOf(month).equals(p.getMonth())
                        && Integer.valueOf(weekOfMonth).equals(p.getWeekOfMonth()))
                .findFirst()
                .orElseGet(WeeklyProgressEntity::new);

        boolean isNew = entity.getId() == null;

        entity.setUser(managedUser);
        entity.setGroup(group);

        entity.setYear(year);
        entity.setMonth(month);
        entity.setWeekOfMonth(weekOfMonth);

        entity.setCommunicationScore(dto.communicationScore());
        entity.setMobilityScore(dto.mobilityScore());
        entity.setMemoryScore(dto.memoryScore());

        entity.setCountAnimo(dto.countAnimo() != null ? dto.countAnimo() : 0);
        entity.setCountFeliz(dto.countFeliz() != null ? dto.countFeliz() : 0);
        entity.setCountApatia(dto.countApatia() != null ? dto.countApatia() : 0);
        entity.setCountRaiva(dto.countRaiva() != null ? dto.countRaiva() : 0);
        entity.setCountTriste(dto.countTriste() != null ? dto.countTriste() : 0);

        entity.setDescription(dto.description());

        if (isNew) {
            entity.setCreatedAt(LocalDateTime.now());
        }

        WeeklyProgressEntity saved = careStore.saveWeeklyProgress(group.getId(), entity);

        activityLogService.createSystemLog(
                managedUser,
                group,
                isNew
                        ? "Progresso semanal registrado"
                        : "Progresso semanal atualizado",
                "Foi "
                        + (isNew ? "registrado" : "atualizado")
                        + " o acompanhamento da Semana "
                        + weekOfMonth
                        + " do mês "
                        + month
                        + "/"
                        + year
                        + ".",
                isNew ? "CREATE_PROGRESS" : "UPDATE_PROGRESS",
                "AUDIT"
        );

        return mapToDTO(saved);
    }

    public List<WeeklyProgressResponseDTO> getGroupProgressHistory(
            UserEntity userLogado) {

        UserEntity managedUser = requireAndEnsureUser(userLogado);
        GroupEntity group = getUserGroup(managedUser);

        return careStore.getWeeklyProgressByGroup(group.getId()).stream()
                .map(this::mapToDTO)
                .toList();
    }

    public void deleteProgress(
            Long id,
            UserEntity userLogado) {

        UserEntity managedUser = requireAndEnsureUser(userLogado);
        GroupEntity group = getUserGroup(managedUser);
        ensureGroupActive(group);
        requireProgressPermission(group, managedUser);

        WeeklyProgressEntity entity = careStore.getWeeklyProgressByGroup(group.getId()).stream()
                .filter(p -> id != null && id.equals(p.getId()))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Registro de progresso não encontrado."
                ));

        if (entity.getGroup() == null
                || !entity.getGroup().getId().equals(group.getId())) {

            throw new AccessDeniedException(
                    "Você não tem permissão para acessar este registro."
            );
        }

        activityLogService.createSystemLog(
                managedUser,
                group,
                "Registro de progresso excluído",
                "Um registro de progresso semanal foi excluído.",
                "DELETE_PROGRESS",
                "AUDIT"
        );

        careStore.deleteWeeklyProgress(group.getId(), entity.getId());
    }

    private void ensureGroupActive(GroupEntity group) {
        if (group == null
                || group.getStatus() == GroupStatus.ARCHIVED) {

            throw new ConflictException(
                    "Este grupo está arquivado e permite somente consultas."
            );
        }
    }

    private void requireProgressPermission(
            GroupEntity group,
            UserEntity user) {

        if (group.getLeader() != null
                && isSameUser(group.getLeader(), user)) {
            return;
        }

        GroupMemberEntity member = careStore.getMembersOfGroup(group.getId()).stream()
                .filter(m -> isSameUser(m.getUser(), user))
                .findFirst()
                .orElseThrow(() -> new AccessDeniedException(
                        "Usuário não pertence a este grupo."
                ));

        if (member.getRole() == GroupRole.LEADER
                || member.isCanEditProgress()) {
            return;
        }

        throw new AccessDeniedException(
                "O líder não concedeu permissão para editar o progresso semanal."
        );
    }

    private WeeklyProgressResponseDTO mapToDTO(
            WeeklyProgressEntity entity) {

        Long groupId = entity.getGroup() != null ? entity.getGroup().getId() : null;

        LocalDateTime referenceDate = entity.getCreatedAt() != null
                ? entity.getCreatedAt()
                : LocalDateTime.now();

        LocalDateTime startPeriod = referenceDate.toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .atStartOfDay();

        LocalDateTime endPeriod = startPeriod
                .plusDays(7)
                .minusNanos(1);

        List<CalendarEventEntity> eventsInPeriod = careStore.getEventsByGroup(groupId).stream()
                .filter(e -> e.getEventDateTime() != null
                        && !e.getEventDateTime().isBefore(startPeriod)
                        && !e.getEventDateTime().isAfter(endPeriod))
                .toList();

        int planned = eventsInPeriod.size();
        int completed = (int) eventsInPeriod.stream()
                .filter(CalendarEventEntity::isCompleted)
                .count();

        return weeklyProgressMapper.toResponseDTO(
                entity,
                planned,
                completed
        );
    }

    private GroupEntity getUserGroup(UserEntity user) {
        if (user == null || ((user.getEmail() == null || user.getEmail().isBlank()) && user.getId() == null)) {
            throw new AccessDeniedException(
                    "Usuário não autenticado."
            );
        }

        return careStore.findGroupByUser(user)
                .orElseThrow(() -> new AccessDeniedException(
                        "Usuário não possui nenhum grupo associado."
                ));
    }

    private UserEntity requireAndEnsureUser(UserEntity userLogado) {
        if (userLogado == null || ((userLogado.getEmail() == null || userLogado.getEmail().isBlank()) && userLogado.getId() == null)) {
            throw new AccessDeniedException("Usuário não autenticado.");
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
}
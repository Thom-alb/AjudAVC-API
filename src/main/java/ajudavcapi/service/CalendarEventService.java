package ajudavcapi.service;

import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import ajudavcapi.domain.dto.calendarEvent.CalendarEventResponseDTO;
import ajudavcapi.domain.dto.calendarEvent.CreateCalendarEventDTO;
import ajudavcapi.domain.entity.CalendarEventEntity;
import ajudavcapi.domain.entity.GroupEntity;
import ajudavcapi.domain.entity.GroupMemberEntity;
import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.domain.enums.GroupRole;
import ajudavcapi.domain.enums.GroupStatus;
import ajudavcapi.exception.ConflictException;
import ajudavcapi.service.store.CareStore;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CalendarEventService {

    private final CareStore careStore;
    private final ActivityLogService activityLogService;

    public CalendarEventResponseDTO createEvent(
            CreateCalendarEventDTO dto,
            UserEntity userLogado) {

        UserEntity managedUser = requireAndEnsureUser(userLogado);
        GroupEntity group = getUserGroup(managedUser);
        ensureGroupActive(group);

        requireRoutinePermission(group, managedUser);

        CalendarEventEntity event = new CalendarEventEntity();
        event.setTitle(dto.title().trim());
        event.setDescription(dto.description());
        event.setEventDateTime(dto.eventDateTime());
        event.setEventCategory(dto.eventCategory().trim());
        event.setCompleted(false);
        event.setCreatedBy(managedUser);
        event.setAssignedUser(
                Boolean.FALSE.equals(dto.assignToCreator())
                        ? null
                        : managedUser);
        event.setGroup(group);

        CalendarEventEntity savedEvent = careStore.saveEvent(group.getId(), event);

        activityLogService.createSystemLog(
                managedUser,
                group,
                "Atividade criada: " + savedEvent.getTitle(),
                "A atividade " + savedEvent.getTitle()
                        + " foi criada na agenda.",
                "CREATE",
                "AUDIT");

        return mapToDTO(savedEvent);
    }

    public List<CalendarEventResponseDTO> getGroupEvents(UserEntity userLogado) {
        UserEntity managedUser = requireAndEnsureUser(userLogado);
        GroupEntity group = getUserGroup(managedUser);

        return careStore.getEventsByGroup(group.getId()).stream()
                .map(this::mapToDTO)
                .toList();
    }

    public CalendarEventResponseDTO assignEvent(
            Long eventId,
            UserEntity userLogado) {

        UserEntity managedUser = requireAndEnsureUser(userLogado);
        GroupEntity group = getUserGroup(managedUser);
        ensureGroupActive(group);

        CalendarEventEntity event = findEventInGroup(eventId, group);

        if (event.getAssignedUser() != null) {
            throw new IllegalArgumentException(
                    "Esta atividade já possui um responsável.");
        }

        event.setAssignedUser(managedUser);

        CalendarEventEntity updated = careStore.saveEvent(group.getId(), event);

        activityLogService.createSystemLog(
                managedUser,
                group,
                "Tarefa assumida: " + event.getTitle(),
                "O cuidador " + managedUser.getName()
                        + " assumiu a atividade " + event.getTitle() + ".",
                "ASSIGN",
                "AUDIT");

        return mapToDTO(updated);
    }

    public CalendarEventResponseDTO toggleEventCompletion(
            Long eventId,
            UserEntity userLogado) {

        UserEntity managedUser = requireAndEnsureUser(userLogado);
        GroupEntity group = getUserGroup(managedUser);
        ensureGroupActive(group);

        CalendarEventEntity event = findEventInGroup(eventId, group);

        requireRoutinePermission(group, managedUser);

        event.setCompleted(!event.isCompleted());

        CalendarEventEntity updatedEvent = careStore.saveEvent(group.getId(), event);

        activityLogService.createSystemLog(
                managedUser,
                group,
                "Status alterado: " + event.getTitle(),
                "A atividade " + event.getTitle()
                        + " foi marcada como "
                        + (event.isCompleted() ? "concluída" : "pendente") + ".",
                event.isCompleted() ? "COMPLETED" : "PENDING",
                "AUDIT");

        return mapToDTO(updatedEvent);
    }

    public void deleteEvent(
            Long eventId,
            UserEntity userLogado) {

        UserEntity managedUser = requireAndEnsureUser(userLogado);
        GroupEntity group = getUserGroup(managedUser);
        ensureGroupActive(group);

        CalendarEventEntity event = findEventInGroup(eventId, group);

        requireRoutinePermission(group, managedUser);

        activityLogService.createSystemLog(
                managedUser,
                group,
                "Atividade excluída: " + event.getTitle(),
                "A atividade " + event.getTitle()
                        + " foi excluída da agenda.",
                "DELETE",
                "AUDIT");

        careStore.deleteEvent(group.getId(), event.getId());
    }

    private void ensureGroupActive(GroupEntity group) {
        if (group == null
                || group.getStatus() == GroupStatus.ARCHIVED) {

            throw new ConflictException(
                    "Este grupo está arquivado e permite somente consultas.");
        }
    }

    private void requireRoutinePermission(
            GroupEntity group,
            UserEntity user) {

        if (isOfficialLeader(group, user)) {
            return;
        }

        GroupMemberEntity member = getGroupMember(group, user);

        if (member.getRole() == GroupRole.LEADER
                || member.isCanEditRoutine()) {
            return;
        }

        throw new AccessDeniedException(
                "O líder não concedeu permissão para editar a rotina.");
    }

    private boolean isOfficialLeader(
            GroupEntity group,
            UserEntity user) {

        return group.getLeader() != null
                && isSameUser(group.getLeader(), user);
    }

    private GroupMemberEntity getGroupMember(
            GroupEntity group,
            UserEntity user) {

        return careStore.getMembersOfGroup(group.getId()).stream()
                .filter(m -> isSameUser(m.getUser(), user))
                .findFirst()
                .orElseThrow(() -> new AccessDeniedException(
                        "Usuário não possui vínculo com este grupo."));
    }

    private CalendarEventEntity findEventInGroup(
            Long eventId,
            GroupEntity group) {

        CalendarEventEntity event = careStore.findEventById(group.getId(), eventId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Evento não encontrado."));

        if (event.getGroup() == null
                || !event.getGroup().getId().equals(group.getId())) {

            throw new AccessDeniedException(
                    "Você não possui acesso a esta atividade.");
        }

        return event;
    }

    private GroupEntity getUserGroup(UserEntity user) {
        if (user == null || ((user.getEmail() == null || user.getEmail().isBlank()) && user.getId() == null)) {
            throw new AccessDeniedException(
                    "Usuário autenticado não encontrado.");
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

    private CalendarEventResponseDTO mapToDTO(CalendarEventEntity entity) {
        return new CalendarEventResponseDTO(
                entity.getId(),
                entity.getTitle(),
                entity.getDescription(),
                entity.getEventDateTime(),
                entity.getEventCategory(),
                entity.isCompleted(),
                entity.getCreatedBy() != null
                        ? entity.getCreatedBy().getName()
                        : "Cuidador",
                entity.getGroup() != null
                        ? entity.getGroup().getId()
                        : null,
                entity.getAssignedUser() != null
                        ? entity.getAssignedUser().getId()
                        : null,
                entity.getAssignedUser() != null
                        ? entity.getAssignedUser().getName()
                        : null);
    }
}
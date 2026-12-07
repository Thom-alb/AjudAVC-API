package ajudavcapi.service.store;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.springframework.stereotype.Component;

import ajudavcapi.domain.entity.ActivityLogEntity;
import ajudavcapi.domain.entity.CalendarEventEntity;
import ajudavcapi.domain.entity.DeviceToken;
import ajudavcapi.domain.entity.DiseaseEntity;
import ajudavcapi.domain.entity.GroupEntity;
import ajudavcapi.domain.entity.GroupMemberEntity;
import ajudavcapi.domain.entity.MonthlySummaryEntity;
import ajudavcapi.domain.entity.PatientEntity;
import ajudavcapi.domain.entity.StrokeEntity;
import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.domain.entity.WeeklyProgressEntity;
import ajudavcapi.domain.dto.sync.CareSnapshotPayload;
import ajudavcapi.domain.dto.sync.CareSnapshotPayload.CareSnapshotData;
import ajudavcapi.service.sync.CareSnapshotService;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class CareStore {

    private final CareSnapshotService careSnapshotService;

    private final AtomicLong userSeq = new AtomicLong(1);
    private final AtomicLong groupSeq = new AtomicLong(1);
    private final AtomicLong memberSeq = new AtomicLong(1);
    private final AtomicLong patientSeq = new AtomicLong(1);
    private final AtomicLong strokeSeq = new AtomicLong(1);
    private final AtomicLong diseaseSeq = new AtomicLong(1);
    private final AtomicLong eventSeq = new AtomicLong(1);
    private final AtomicLong logSeq = new AtomicLong(1);
    private final AtomicLong progressSeq = new AtomicLong(1);
    private final AtomicLong summarySeq = new AtomicLong(1);
    private final AtomicLong deviceTokenSeq = new AtomicLong(1);

    // Chave: email normalizado (lowercase)
    private final Map<String, UserEntity> usersByEmail = new ConcurrentHashMap<>();

    // Chave: groupId
    private final Map<Long, GroupEntity> groupsById = new ConcurrentHashMap<>();
    private final Map<Long, List<GroupMemberEntity>> membersByGroupId = new ConcurrentHashMap<>();
    private final Map<Long, List<CalendarEventEntity>> eventsByGroupId = new ConcurrentHashMap<>();
    private final Map<Long, List<ActivityLogEntity>> logsByGroupId = new ConcurrentHashMap<>();
    private final Map<Long, List<WeeklyProgressEntity>> progressByGroupId = new ConcurrentHashMap<>();
    private final Map<Long, List<MonthlySummaryEntity>> summariesByGroupId = new ConcurrentHashMap<>();

    // Chave: token do dispositivo
    private final Map<String, DeviceToken> deviceTokensByValue = new ConcurrentHashMap<>();

    /* ----------------------- Snapshot / Sync JSON ----------------------- */

    public synchronized CareSnapshotPayload exportSnapshot(String deviceId) {
        List<PatientEntity> patients = new ArrayList<>();
        List<StrokeEntity> strokes = new ArrayList<>();
        List<DiseaseEntity> diseases = new ArrayList<>();

        for (GroupEntity group : groupsById.values()) {
            PatientEntity patient = group.getPatient();
            if (patient != null) {
                patients.add(patient);
                if (patient.getStrokes() != null) {
                    strokes.addAll(patient.getStrokes());
                }
                if (patient.getDiseases() != null) {
                    diseases.addAll(patient.getDiseases());
                }
            }
        }

        CareSnapshotData data = new CareSnapshotData(
                new ArrayList<>(usersByEmail.values()),
                new ArrayList<>(groupsById.values()),
                flatten(membersByGroupId),
                patients,
                strokes,
                diseases,
                flatten(eventsByGroupId),
                flatten(logsByGroupId),
                flatten(progressByGroupId),
                flatten(summariesByGroupId),
                new ArrayList<>(deviceTokensByValue.values())
        );

        return careSnapshotService.buildSnapshot(data, deviceId);
    }

    public synchronized void importSnapshot(CareSnapshotPayload payload) {
        // 1. Valida schemaVersion e SHA-256 antes de alterar o estado em memória
        CareSnapshotData incoming = careSnapshotService.validateAndExtractData(payload);

        Map<String, UserEntity> nextUsersByEmail = new HashMap<>();
        Map<Long, UserEntity> usersById = new HashMap<>();
        Map<Long, GroupEntity> nextGroupsById = new HashMap<>();
        Map<Long, PatientEntity> patientsById = new HashMap<>();

        Map<Long, List<GroupMemberEntity>> nextMembersByGroupId = new HashMap<>();
        Map<Long, List<CalendarEventEntity>> nextEventsByGroupId = new HashMap<>();
        Map<Long, List<ActivityLogEntity>> nextLogsByGroupId = new HashMap<>();
        Map<Long, List<WeeklyProgressEntity>> nextProgressByGroupId = new HashMap<>();
        Map<Long, List<MonthlySummaryEntity>> nextSummariesByGroupId = new HashMap<>();
        Map<String, DeviceToken> nextTokensByValue = new HashMap<>();

        List<Long> allMemberIds = new ArrayList<>();
        List<Long> allStrokeIds = new ArrayList<>();
        List<Long> allDiseaseIds = new ArrayList<>();
        List<Long> allEventIds = new ArrayList<>();
        List<Long> allLogIds = new ArrayList<>();
        List<Long> allProgressIds = new ArrayList<>();
        List<Long> allSummaryIds = new ArrayList<>();
        List<Long> allTokenIds = new ArrayList<>();

        // 2. Usuários
        for (UserEntity user : safeList(incoming.getUsers())) {
            if (user == null) {
                continue;
            }
            String normalizedEmail = normalizeEmail(user.getEmail());
            if (normalizedEmail != null) {
                user.setEmail(normalizedEmail);
                nextUsersByEmail.put(normalizedEmail, user);
            }
            if (user.getId() != null) {
                usersById.put(user.getId(), user);
            }
        }

        // 3. Pacientes (prepara listas para reidratar AVCs e doenças)
        for (PatientEntity patient : safeList(incoming.getPatients())) {
            if (patient != null && patient.getId() != null) {
                patient.setStrokes(new ArrayList<>());
                patient.setDiseases(new ArrayList<>());
                patientsById.put(patient.getId(), patient);
            }
        }

        // 4. Grupos + vínculo com líder e paciente
        for (GroupEntity group : safeList(incoming.getGroups())) {
            if (group.getPatient() != null && group.getPatient().getId() != null) {
                PatientEntity linkedPatient = patientsById.getOrDefault(
                        group.getPatient().getId(),
                        group.getPatient());

                if (linkedPatient.getUser() != null && linkedPatient.getUser().getId() != null) {
                    linkedPatient.setUser(usersById.getOrDefault(
                            linkedPatient.getUser().getId(),
                            linkedPatient.getUser()));
                }

                linkedPatient.setGroup(group);
                group.setPatient(linkedPatient);
                patientsById.putIfAbsent(linkedPatient.getId(), linkedPatient);
            }
            group.setMembers(new ArrayList<>());
            nextGroupsById.put(group.getId(), group);
        }

        // 5. AVCs e Doenças reidratados no PatientEntity
        for (StrokeEntity stroke : safeList(incoming.getStrokes())) {
            if (stroke == null) {
                continue;
            }
            if (stroke.getId() != null) {
                allStrokeIds.add(stroke.getId());
            }
            if (stroke.getPatient() != null && stroke.getPatient().getId() != null) {
                PatientEntity owner = patientsById.get(stroke.getPatient().getId());
                if (owner != null) {
                    owner.addStroke(stroke);
                }
            }
        }

        for (DiseaseEntity disease : safeList(incoming.getDiseases())) {
            if (disease == null) {
                continue;
            }
            if (disease.getId() != null) {
                allDiseaseIds.add(disease.getId());
            }
            if (disease.getPatient() != null && disease.getPatient().getId() != null) {
                PatientEntity owner = patientsById.get(disease.getPatient().getId());
                if (owner != null) {
                    owner.addDisease(disease);
                }
            }
        }

        // 6. Membros de grupo
        for (GroupMemberEntity member : safeList(incoming.getGroupMembers())) {
            if (member == null || member.getGroup() == null || member.getGroup().getId() == null) {
                continue;
            }
            Long gId = member.getGroup().getId();
            GroupEntity group = nextGroupsById.get(gId);
            if (group == null) {
                continue;
            }
            member.setGroup(group);
            if (member.getUser() != null && member.getUser().getId() != null) {
                member.setUser(usersById.getOrDefault(member.getUser().getId(), member.getUser()));
            }
            if (member.getId() != null) {
                allMemberIds.add(member.getId());
            }
            group.addMember(member);
            nextMembersByGroupId.computeIfAbsent(gId, k -> new ArrayList<>()).add(member);
        }

        // 7. Eventos de agenda
        for (CalendarEventEntity event : safeList(incoming.getCalendarEvents())) {
            if (event == null || event.getGroup() == null || event.getGroup().getId() == null) {
                continue;
            }
            Long gId = event.getGroup().getId();
            GroupEntity group = nextGroupsById.get(gId);
            if (group == null) {
                continue;
            }
            event.setGroup(group);
            if (event.getCreatedBy() != null && event.getCreatedBy().getId() != null) {
                event.setCreatedBy(usersById.getOrDefault(event.getCreatedBy().getId(), event.getCreatedBy()));
            }
            if (event.getAssignedUser() != null && event.getAssignedUser().getId() != null) {
                event.setAssignedUser(usersById.getOrDefault(event.getAssignedUser().getId(), event.getAssignedUser()));
            }
            if (event.getId() != null) {
                allEventIds.add(event.getId());
            }
            nextEventsByGroupId.computeIfAbsent(gId, k -> new ArrayList<>()).add(event);
        }

        // 8. Logs de atividade
        for (ActivityLogEntity log : safeList(incoming.getActivityLogs())) {
            if (log == null || log.getGroup() == null || log.getGroup().getId() == null) {
                continue;
            }
            Long gId = log.getGroup().getId();
            GroupEntity group = nextGroupsById.get(gId);
            if (group == null) {
                continue;
            }
            relinkGroupAndUser(log::getGroup, log::setGroup, log::getUser, log::setUser, nextGroupsById, usersById);
            if (log.getId() != null) {
                allLogIds.add(log.getId());
            }
            nextLogsByGroupId.computeIfAbsent(gId, k -> new ArrayList<>()).add(log);
        }

        // 9. Progresso semanal
        for (WeeklyProgressEntity wp : safeList(incoming.getWeeklyProgress())) {
            if (wp == null || wp.getGroup() == null || wp.getGroup().getId() == null) {
                continue;
            }
            Long gId = wp.getGroup().getId();
            GroupEntity group = nextGroupsById.get(gId);
            if (group == null) {
                continue;
            }
            relinkGroupAndUser(wp::getGroup, wp::setGroup, wp::getUser, wp::setUser, nextGroupsById, usersById);
            if (wp.getId() != null) {
                allProgressIds.add(wp.getId());
            }
            nextProgressByGroupId.computeIfAbsent(gId, k -> new ArrayList<>()).add(wp);
        }

        // 10. Resumos mensais
        for (MonthlySummaryEntity ms : safeList(incoming.getMonthlySummaries())) {
            if (ms == null || ms.getGroup() == null || ms.getGroup().getId() == null) {
                continue;
            }
            Long gId = ms.getGroup().getId();
            GroupEntity group = nextGroupsById.get(gId);
            if (group == null) {
                continue;
            }
            ms.setGroup(group);
            if (ms.getId() != null) {
                allSummaryIds.add(ms.getId());
            }
            nextSummariesByGroupId.computeIfAbsent(gId, k -> new ArrayList<>()).add(ms);
        }

        // 11. Device Tokens
        for (DeviceToken token : safeList(incoming.getDeviceTokens())) {
            if (token == null || token.getToken() == null || token.getToken().isBlank()) {
                continue;
            }
            if (token.getUser() != null && token.getUser().getId() != null) {
                token.setUser(usersById.getOrDefault(token.getUser().getId(), token.getUser()));
            }
            if (token.getId() != null) {
                allTokenIds.add(token.getId());
            }
            nextTokensByValue.put(token.getToken().trim(), token);
        }

        // 12. Troca atômica do estado em memória
        replaceMap(usersByEmail, nextUsersByEmail);
        replaceMap(groupsById, nextGroupsById);
        replaceMap(membersByGroupId, nextMembersByGroupId);
        replaceMap(eventsByGroupId, nextEventsByGroupId);
        replaceMap(logsByGroupId, nextLogsByGroupId);
        replaceMap(progressByGroupId, nextProgressByGroupId);
        replaceMap(summariesByGroupId, nextSummariesByGroupId);
        replaceMap(deviceTokensByValue, nextTokensByValue);

        // 13. Atualiza contadores de sequência para evitar colisão de IDs
        syncSequence(userSeq, usersById.keySet());
        syncSequence(groupSeq, nextGroupsById.keySet());
        syncSequence(memberSeq, allMemberIds);
        syncSequence(patientSeq, patientsById.keySet());
        syncSequence(strokeSeq, allStrokeIds);
        syncSequence(diseaseSeq, allDiseaseIds);
        syncSequence(eventSeq, allEventIds);
        syncSequence(logSeq, allLogIds);
        syncSequence(progressSeq, allProgressIds);
        syncSequence(summarySeq, allSummaryIds);
        syncSequence(deviceTokenSeq, allTokenIds);
    }

    /* ----------------------------- Usuários ----------------------------- */

    public UserEntity ensureUser(UserEntity user) {
        if (user == null) {
            throw new IllegalArgumentException("Usuário não identificado.");
        }

        String normalizedEmail = normalizeEmail(user.getEmail());
        if (normalizedEmail == null) {
            throw new IllegalArgumentException("E-mail do usuário é obrigatório.");
        }

        return usersByEmail.compute(normalizedEmail, (emailKey, existing) -> {
            UserEntity target = existing != null ? existing : user;
            if (target.getId() == null) {
                target.setId(userSeq.getAndIncrement());
            }
            target.setEmail(emailKey);
            if (target.getName() == null || target.getName().isBlank()) {
                target.setName(user.getName() != null && !user.getName().isBlank()
                        ? user.getName()
                        : emailKey);
            }
            if (user.getRole() != null) {
                target.setRole(user.getRole());
            }
            if (user.getProvider() != null) {
                target.setProvider(user.getProvider());
            }
            return target;
        });
    }

    public Optional<UserEntity> findUserByEmail(String email) {
        String normalized = normalizeEmail(email);
        if (normalized == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(usersByEmail.get(normalized));
    }

    public Optional<UserEntity> findUserById(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return usersByEmail.values().stream()
                .filter(u -> id.equals(u.getId()))
                .findFirst();
    }

    public List<UserEntity> findAllUsers() {
        return new ArrayList<>(usersByEmail.values());
    }

    public void removeUserByEmail(String email) {
        String normalized = normalizeEmail(email);
        if (normalized != null) {
            usersByEmail.remove(normalized);
        }
    }

    /* ------------------------------ Grupos ------------------------------ */

    public GroupEntity saveGroup(GroupEntity group) {
        Objects.requireNonNull(group, "Grupo não pode ser nulo.");

        if (group.getId() == null) {
            group.setId(groupSeq.getAndIncrement());
        }

        if (group.getLeader() != null) {
            UserEntity managedLeader = ensureUser(group.getLeader());
            group.setLeader(managedLeader);
        }

        if (group.getPatient() != null) {
            assignPatientIds(group.getPatient());
            group.getPatient().setGroup(group);
        }

        groupsById.put(group.getId(), group);

        List<GroupMemberEntity> groupMembers = membersByGroupId.computeIfAbsent(
                group.getId(), k -> new ArrayList<>());

        synchronized (groupMembers) {
            for (GroupMemberEntity m : group.getMembers()) {
                if (m.getId() == null) {
                    m.setId(memberSeq.getAndIncrement());
                }
                if (m.getUser() != null) {
                    m.setUser(ensureUser(m.getUser()));
                }
                m.setGroup(group);
            }
            groupMembers.clear();
            groupMembers.addAll(group.getMembers());
        }

        return group;
    }

    public Optional<GroupEntity> findGroupById(Long groupId) {
        if (groupId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(groupsById.get(groupId));
    }

    public Optional<GroupEntity> findGroupByInviteCode(String inviteCode) {
        if (inviteCode == null || inviteCode.isBlank()) {
            return Optional.empty();
        }
        String target = inviteCode.trim().toUpperCase();
        return groupsById.values().stream()
                .filter(g -> g.getInviteCode() != null && target.equalsIgnoreCase(g.getInviteCode()))
                .findFirst();
    }

    public boolean existsGroupByInviteCode(String inviteCode) {
        return findGroupByInviteCode(inviteCode).isPresent();
    }

    public Optional<GroupEntity> findGroupByUser(UserEntity user) {
        if (user == null) {
            return Optional.empty();
        }

        String userEmail = normalizeEmail(user.getEmail());
        Long userId = user.getId();

        return groupsById.values().stream()
                .filter(group -> matchesUser(group.getLeader(), userEmail, userId)
                        || getMembersOfGroup(group.getId()).stream()
                                .anyMatch(m -> matchesUser(m.getUser(), userEmail, userId)))
                .findFirst();
    }

    public void deleteGroup(Long groupId) {
        if (groupId == null) {
            return;
        }
        groupsById.remove(groupId);
        membersByGroupId.remove(groupId);
        eventsByGroupId.remove(groupId);
        logsByGroupId.remove(groupId);
        progressByGroupId.remove(groupId);
        summariesByGroupId.remove(groupId);
    }

    /* ----------------------------- Membros ------------------------------ */

    public List<GroupMemberEntity> getMembersOfGroup(Long groupId) {
        if (groupId == null) {
            return List.of();
        }
        List<GroupMemberEntity> list = membersByGroupId.get(groupId);
        if (list == null) {
            return List.of();
        }
        synchronized (list) {
            return new ArrayList<>(list);
        }
    }

    public GroupMemberEntity saveMember(Long groupId, GroupMemberEntity member) {
        Objects.requireNonNull(groupId, "groupId é obrigatório.");
        Objects.requireNonNull(member, "Membro não pode ser nulo.");

        if (member.getId() == null) {
            member.setId(memberSeq.getAndIncrement());
        }
        if (member.getUser() != null) {
            member.setUser(ensureUser(member.getUser()));
        }

        GroupEntity group = groupsById.get(groupId);
        if (group != null) {
            member.setGroup(group);
            boolean existsInGroup = group.getMembers().stream()
                    .anyMatch(existing -> existing.getId() != null && existing.getId().equals(member.getId()));
            if (!existsInGroup) {
                group.addMember(member);
            }
        }

        List<GroupMemberEntity> list = membersByGroupId.computeIfAbsent(groupId, k -> new ArrayList<>());
        synchronized (list) {
            list.removeIf(existing -> existing.getId() != null && existing.getId().equals(member.getId()));
            list.add(member);
        }
        return member;
    }

    public void removeMember(Long groupId, Long memberId) {
        if (groupId == null || memberId == null) {
            return;
        }
        GroupEntity group = groupsById.get(groupId);
        if (group != null) {
            group.getMembers().removeIf(m -> memberId.equals(m.getId()));
        }
        List<GroupMemberEntity> list = membersByGroupId.get(groupId);
        if (list != null) {
            synchronized (list) {
                list.removeIf(m -> memberId.equals(m.getId()));
            }
        }
    }

    /* ------------------------ Agenda / Eventos -------------------------- */

    public CalendarEventEntity saveEvent(Long groupId, CalendarEventEntity event) {
        Objects.requireNonNull(groupId, "groupId é obrigatório.");
        Objects.requireNonNull(event, "Evento não pode ser nulo.");

        if (event.getId() == null) {
            event.setId(eventSeq.getAndIncrement());
        }

        GroupEntity group = groupsById.get(groupId);
        if (group != null && event.getGroup() == null) {
            event.setGroup(group);
        }

        List<CalendarEventEntity> list = eventsByGroupId.computeIfAbsent(groupId, k -> new ArrayList<>());
        synchronized (list) {
            list.removeIf(existing -> existing.getId() != null && existing.getId().equals(event.getId()));
            list.add(event);
        }
        return event;
    }

    public List<CalendarEventEntity> getEventsByGroup(Long groupId) {
        if (groupId == null) {
            return List.of();
        }
        List<CalendarEventEntity> list = eventsByGroupId.get(groupId);
        if (list == null) {
            return List.of();
        }
        synchronized (list) {
            return list.stream()
                    .sorted(Comparator.comparing(
                            CalendarEventEntity::getEventDateTime,
                            Comparator.nullsLast(Comparator.naturalOrder())))
                    .toList();
        }
    }

    public Optional<CalendarEventEntity> findEventById(Long groupId, Long eventId) {
        if (groupId == null || eventId == null) {
            return Optional.empty();
        }
        return getEventsByGroup(groupId).stream()
                .filter(e -> eventId.equals(e.getId()))
                .findFirst();
    }

    public void deleteEvent(Long groupId, Long eventId) {
        if (groupId == null || eventId == null) {
            return;
        }
        List<CalendarEventEntity> list = eventsByGroupId.get(groupId);
        if (list != null) {
            synchronized (list) {
                list.removeIf(e -> eventId.equals(e.getId()));
            }
        }
    }

    /* --------------------- Atividades e Auditoria ----------------------- */

    public ActivityLogEntity saveLog(Long groupId, ActivityLogEntity log) {
        Objects.requireNonNull(groupId, "groupId é obrigatório.");
        Objects.requireNonNull(log, "Registro de atividade não pode ser nulo.");

        if (log.getId() == null) {
            log.setId(logSeq.getAndIncrement());
        }

        GroupEntity group = groupsById.get(groupId);
        if (group != null && log.getGroup() == null) {
            log.setGroup(group);
        }

        List<ActivityLogEntity> list = logsByGroupId.computeIfAbsent(groupId, k -> new ArrayList<>());
        synchronized (list) {
            list.removeIf(existing -> existing.getId() != null && existing.getId().equals(log.getId()));
            list.add(log);
        }
        return log;
    }

    public List<ActivityLogEntity> getLogsByGroup(Long groupId) {
        if (groupId == null) {
            return List.of();
        }
        List<ActivityLogEntity> list = logsByGroupId.get(groupId);
        if (list == null) {
            return List.of();
        }
        synchronized (list) {
            return list.stream()
                    .sorted(Comparator.comparing(
                            ActivityLogEntity::getActivityDate,
                            Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();
        }
    }

    public Optional<ActivityLogEntity> findLogById(Long groupId, Long logId) {
        if (groupId == null || logId == null) {
            return Optional.empty();
        }
        return getLogsByGroup(groupId).stream()
                .filter(l -> logId.equals(l.getId()))
                .findFirst();
    }

    public void deleteLog(Long groupId, Long logId) {
        if (groupId == null || logId == null) {
            return;
        }
        List<ActivityLogEntity> list = logsByGroupId.get(groupId);
        if (list != null) {
            synchronized (list) {
                list.removeIf(l -> logId.equals(l.getId()));
            }
        }
    }

    /* --------------------- Progresso e Resumos -------------------------- */

    public WeeklyProgressEntity saveWeeklyProgress(Long groupId, WeeklyProgressEntity progress) {
        Objects.requireNonNull(groupId, "groupId é obrigatório.");
        Objects.requireNonNull(progress, "Progresso semanal não pode ser nulo.");

        if (progress.getId() == null) {
            progress.setId(progressSeq.getAndIncrement());
        }

        GroupEntity group = groupsById.get(groupId);
        if (group != null && progress.getGroup() == null) {
            progress.setGroup(group);
        }

        List<WeeklyProgressEntity> list = progressByGroupId.computeIfAbsent(groupId, k -> new ArrayList<>());
        synchronized (list) {
            list.removeIf(existing -> existing.getId() != null && existing.getId().equals(progress.getId()));
            list.add(progress);
        }
        return progress;
    }

    public List<WeeklyProgressEntity> getWeeklyProgressByGroup(Long groupId) {
        if (groupId == null) {
            return List.of();
        }
        List<WeeklyProgressEntity> list = progressByGroupId.get(groupId);
        if (list == null) {
            return List.of();
        }
        synchronized (list) {
            return list.stream()
                    .sorted(Comparator
                            .comparing(WeeklyProgressEntity::getYear, Comparator.nullsLast(Comparator.reverseOrder()))
                            .thenComparing(WeeklyProgressEntity::getMonth,
                                    Comparator.nullsLast(Comparator.reverseOrder()))
                            .thenComparing(WeeklyProgressEntity::getWeekOfMonth,
                                    Comparator.nullsLast(Comparator.naturalOrder())))
                    .toList();
        }
    }

    public void deleteWeeklyProgress(Long groupId, Long progressId) {
        if (groupId == null || progressId == null) {
            return;
        }
        List<WeeklyProgressEntity> list = progressByGroupId.get(groupId);
        if (list != null) {
            synchronized (list) {
                list.removeIf(p -> progressId.equals(p.getId()));
            }
        }
    }

    public MonthlySummaryEntity saveMonthlySummary(Long groupId, MonthlySummaryEntity summary) {
        Objects.requireNonNull(groupId, "groupId é obrigatório.");
        Objects.requireNonNull(summary, "Resumo mensal não pode ser nulo.");

        if (summary.getId() == null) {
            summary.setId(summarySeq.getAndIncrement());
        }

        GroupEntity group = groupsById.get(groupId);
        if (group != null && summary.getGroup() == null) {
            summary.setGroup(group);
        }

        List<MonthlySummaryEntity> list = summariesByGroupId.computeIfAbsent(groupId, k -> new ArrayList<>());
        synchronized (list) {
            list.removeIf(existing -> existing.getId() != null && existing.getId().equals(summary.getId()));
            list.add(summary);
        }
        return summary;
    }

    public List<MonthlySummaryEntity> getMonthlySummariesByGroup(Long groupId) {
        if (groupId == null) {
            return List.of();
        }
        List<MonthlySummaryEntity> list = summariesByGroupId.get(groupId);
        if (list == null) {
            return List.of();
        }
        synchronized (list) {
            return list.stream()
                    .sorted(Comparator
                            .comparing(MonthlySummaryEntity::getYear, Comparator.nullsLast(Comparator.reverseOrder()))
                            .thenComparing(MonthlySummaryEntity::getMonth,
                                    Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();
        }
    }

    /* -------------------------- Device Tokens --------------------------- */

    public DeviceToken saveDeviceToken(DeviceToken token) {
        Objects.requireNonNull(token, "DeviceToken não pode ser nulo.");
        if (token.getId() == null) {
            token.setId(deviceTokenSeq.getAndIncrement());
        }
        if (token.getToken() != null && !token.getToken().isBlank()) {
            deviceTokensByValue.put(token.getToken(), token);
        }
        return token;
    }

    public Optional<DeviceToken> findDeviceTokenByToken(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(deviceTokensByValue.get(token.trim()));
    }

    public void deleteDeviceToken(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        deviceTokensByValue.remove(token.trim());
    }

    /* ----------------------------- Helpers ------------------------------ */

    private void assignPatientIds(PatientEntity patient) {
        if (patient.getId() == null) {
            patient.setId(patientSeq.getAndIncrement());
        }
        if (patient.getStrokes() != null) {
            patient.getStrokes().forEach(s -> {
                if (s.getId() == null) {
                    s.setId(strokeSeq.getAndIncrement());
                }
            });
        }
        if (patient.getDiseases() != null) {
            patient.getDiseases().forEach(d -> {
                if (d.getId() == null) {
                    d.setId(diseaseSeq.getAndIncrement());
                }
            });
        }
    }

    private <T> List<T> flatten(Map<Long, List<T>> grouped) {
        List<T> result = new ArrayList<>();
        for (List<T> list : grouped.values()) {
            if (list != null) {
                synchronized (list) {
                    result.addAll(list);
                }
            }
        }
        return result;
    }

    private void relinkGroupAndUser(
            Supplier<GroupEntity> getGroup,
            Consumer<GroupEntity> setGroup,
            Supplier<UserEntity> getUser,
            Consumer<UserEntity> setUser,
            Map<Long, GroupEntity> groups,
            Map<Long, UserEntity> users) {

        GroupEntity g = getGroup.get();
        if (g != null && g.getId() != null && groups.containsKey(g.getId())) {
            setGroup.accept(groups.get(g.getId()));
        }

        UserEntity u = getUser.get();
        if (u != null && u.getId() != null && users.containsKey(u.getId())) {
            setUser.accept(users.get(u.getId()));
        }
    }

    private <K, V> void replaceMap(Map<K, V> target, Map<K, V> source) {
        target.clear();
        target.putAll(source);
    }

    private void syncSequence(AtomicLong sequence, Iterable<Long> ids) {
        long maxId = 0L;
        for (Long id : ids) {
            if (id != null && id > maxId) {
                maxId = id;
            }
        }
        sequence.set(maxId + 1);
    }

    private <T> List<T> safeList(List<T> list) {
        return list != null ? list : List.of();
    }

    private boolean matchesUser(UserEntity candidate, String targetEmail, Long targetId) {
        if (candidate == null) {
            return false;
        }
        String candidateEmail = normalizeEmail(candidate.getEmail());
        if (targetEmail != null && candidateEmail != null) {
            return targetEmail.equals(candidateEmail);
        }
        return targetId != null && targetId.equals(candidate.getId());
    }

    private String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        return email.trim().toLowerCase();
    }
}
package ajudavcapi.domain.dto.group;

import ajudavcapi.domain.dto.patient.PatientResponseDTO;
import ajudavcapi.domain.entity.GroupEntity;
import ajudavcapi.domain.mapper.PatientMapper;

public record GroupResponseDTO(
    Long id,
    String name,
    String inviteCode,
    String patientName,
    Long patientId,
    PatientResponseDTO patient,
    Long leaderId,
    Long patientUserId,
    boolean selfManaged
) {
    public GroupResponseDTO(GroupEntity entity) {
        this(
            entity.getId(),
            entity.getName(),
            entity.getInviteCode(),
            entity.getPatient() != null ? entity.getPatient().getName() : null,
            entity.getPatient() != null ? entity.getPatient().getId() : null,
            PatientMapper.toResponse(entity.getPatient(), entity.getId()),
            entity.getLeader() != null ? entity.getLeader().getId() : null,
            extractPatientUserId(entity),
            extractPatientUserId(entity) != null
        );
    }

    private static Long extractPatientUserId(GroupEntity entity) {
        if (entity == null || entity.getPatient() == null || entity.getPatient().getUser() == null) {
            return null;
        }
        return entity.getPatient().getUser().getId();
    }
}
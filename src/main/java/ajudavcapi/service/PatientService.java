package ajudavcapi.service;

import java.util.concurrent.atomic.AtomicLong;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import ajudavcapi.domain.dto.patient.CreatePatientDTO;
import ajudavcapi.domain.dto.patient.PatientResponseDTO;
import ajudavcapi.domain.dto.patient.UpdatePatientDTO;
import ajudavcapi.domain.entity.GroupEntity;
import ajudavcapi.domain.entity.PatientEntity;
import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.domain.mapper.PatientMapper;
import ajudavcapi.exception.ConflictException;
import ajudavcapi.exception.GroupNotFoundException;
import ajudavcapi.exception.ResourceNotFoundException;
import ajudavcapi.service.store.CareStore;

@Service
public class PatientService {

    private static final AtomicLong PATIENT_ID_SEQ = new AtomicLong(1);
    private static final AtomicLong STROKE_ID_SEQ = new AtomicLong(1);
    private static final AtomicLong DISEASE_ID_SEQ = new AtomicLong(1);

    private final CareStore careStore;

    public PatientService(CareStore careStore) {
        this.careStore = careStore;
    }

    public PatientResponseDTO createPatient(CreatePatientDTO dto, UserEntity userLogado) {
        GroupEntity group = findGroupByUser(userLogado);

        if (group.getPatient() != null) {
            throw new ConflictException("Este grupo já possui um paciente cadastrado.");
        }

        PatientEntity patient = PatientMapper.toEntity(dto);
        group.setPatient(patient);
        GroupEntity savedGroup = careStore.saveGroup(group);

        return PatientMapper.toResponse(savedGroup.getPatient(), savedGroup.getId());
    }

    public PatientResponseDTO getPatientByGroup(UserEntity userLogado) {
        GroupEntity group = findGroupByUser(userLogado);
        PatientEntity patient = group.getPatient();

        if (patient == null) {
            throw new ResourceNotFoundException("Nenhum paciente cadastrado para este grupo.");
        }

        return PatientMapper.toResponse(patient, group.getId());
    }

    public PatientResponseDTO updatePatient(Long id, UpdatePatientDTO dto, UserEntity userLogado) {
        GroupEntity group = findGroupByUser(userLogado);
        PatientEntity patient = group.getPatient();

        if (patient == null || patient.getId() == null || !patient.getId().equals(id)) {
            throw new ResourceNotFoundException("Paciente não encontrado com o ID fornecido.");
        }

        PatientMapper.applyUpdate(patient, dto);
        GroupEntity savedGroup = careStore.saveGroup(group);

        return PatientMapper.toResponse(savedGroup.getPatient(), savedGroup.getId());
    }

    private GroupEntity findGroupByUser(UserEntity userLogado) {
        if (userLogado == null) {
            throw new AccessDeniedException("Usuário autenticado não identificado.");
        }

        return careStore.findGroupByUser(userLogado)
                .orElseThrow(() -> new GroupNotFoundException("Usuário não está vinculado a um grupo."));
    }

    private void assignIdsIfMissing(PatientEntity patient) {
        if (patient.getId() == null) {
            patient.setId(PATIENT_ID_SEQ.getAndIncrement());
        }
        if (patient.getStrokes() != null) {
            patient.getStrokes().forEach(s -> {
                if (s.getId() == null) {
                    s.setId(STROKE_ID_SEQ.getAndIncrement());
                }
            });
        }
        if (patient.getDiseases() != null) {
            patient.getDiseases().forEach(d -> {
                if (d.getId() == null) {
                    d.setId(DISEASE_ID_SEQ.getAndIncrement());
                }
            });
        }
    }
}
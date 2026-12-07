package ajudavcapi.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import ajudavcapi.domain.dto.monthlySummary.MonthlySummaryResponseDTO;
import ajudavcapi.domain.entity.GroupEntity;
import ajudavcapi.domain.entity.MonthlySummaryEntity;
import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.domain.entity.WeeklyProgressEntity;
import ajudavcapi.service.store.CareStore;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class MonthlySummaryService {

    private final CareStore careStore;

    public MonthlySummaryResponseDTO getOrCalculateSummary(
            Integer month,
            Integer year,
            UserEntity userLogado) {

        UserEntity managedUser = requireAndEnsureUser(userLogado);
        GroupEntity group = getUserGroup(managedUser);
        Long groupId = group.getId();

        // Procura um resumo já existente para o mês/ano do grupo na CareStore.
        Optional<MonthlySummaryEntity> existing = careStore.getMonthlySummariesByGroup(groupId).stream()
                .filter(s -> month != null && month.equals(s.getMonth())
                        && year != null && year.equals(s.getYear()))
                .findFirst();

        // Busca as avaliações semanais do período na CareStore.
        List<WeeklyProgressEntity> progressList = careStore.getWeeklyProgressByGroup(groupId).stream()
                .filter(p -> month != null && month.equals(p.getMonth())
                        && year != null && year.equals(p.getYear()))
                .toList();

        // Se não houver avaliações semanais, preserva o resumo já existente ou retorna zerado.
        if (progressList.isEmpty()) {
            if (existing.isPresent()) {
                return mapToDTO(existing.get());
            }

            return new MonthlySummaryResponseDTO(
                    null, month, year,
                    0.0, 0.0, 0.0,
                    0, 0, 0, 0, 0,
                    null, groupId);
        }

        // Calcula as médias dos indicadores.
        double avgComm = progressList.stream()
                .mapToInt(WeeklyProgressEntity::getCommunicationScore)
                .average()
                .orElse(0.0);

        double avgMob = progressList.stream()
                .mapToInt(WeeklyProgressEntity::getMobilityScore)
                .average()
                .orElse(0.0);

        double avgMem = progressList.stream()
                .mapToInt(WeeklyProgressEntity::getMemoryScore)
                .average()
                .orElse(0.0);

        // Soma os registros de humor das avaliações semanais.
        int cAnimo = progressList.stream()
                .mapToInt(p -> p.getCountAnimo() == null ? 0 : p.getCountAnimo())
                .sum();

        int cFeliz = progressList.stream()
                .mapToInt(p -> p.getCountFeliz() == null ? 0 : p.getCountFeliz())
                .sum();

        int cApatia = progressList.stream()
                .mapToInt(p -> p.getCountApatia() == null ? 0 : p.getCountApatia())
                .sum();

        int cRaiva = progressList.stream()
                .mapToInt(p -> p.getCountRaiva() == null ? 0 : p.getCountRaiva())
                .sum();

        int cTriste = progressList.stream()
                .mapToInt(p -> p.getCountTriste() == null ? 0 : p.getCountTriste())
                .sum();

        // Atualiza o resumo existente ou cria um novo.
        MonthlySummaryEntity summary = existing.orElseGet(() -> {
            MonthlySummaryEntity newEntity = new MonthlySummaryEntity();
            newEntity.setGroup(group);
            newEntity.setMonth(month);
            newEntity.setYear(year);
            newEntity.setCreatedAt(LocalDateTime.now());
            return newEntity;
        });

        summary.setAverageCommunication(avgComm);
        summary.setAverageMobility(avgMob);
        summary.setAverageMemory(avgMem);

        summary.setCountAnimo(cAnimo);
        summary.setCountFeliz(cFeliz);
        summary.setCountApatia(cApatia);
        summary.setCountRaiva(cRaiva);
        summary.setCountTriste(cTriste);

        MonthlySummaryEntity saved = careStore.saveMonthlySummary(groupId, summary);

        return mapToDTO(saved);
    }

    public List<MonthlySummaryResponseDTO> getGroupSummaries(UserEntity userLogado) {
        UserEntity managedUser = requireAndEnsureUser(userLogado);
        Long groupId = getUserGroup(managedUser).getId();

        return careStore.getMonthlySummariesByGroup(groupId).stream()
                .map(this::mapToDTO)
                .toList();
    }

    private GroupEntity getUserGroup(UserEntity user) {
        if (user == null) {
            throw new IllegalArgumentException("Usuário autenticado não encontrado.");
        }
        return careStore.findGroupByUser(user)
                .orElseThrow(() -> new IllegalArgumentException("Usuário não possui nenhum grupo associado."));
    }

    private UserEntity requireAndEnsureUser(UserEntity userLogado) {
        if (userLogado == null || ((userLogado.getEmail() == null || userLogado.getEmail().isBlank()) && userLogado.getId() == null)) {
            throw new IllegalArgumentException("Usuário autenticado não encontrado.");
        }
        return careStore.ensureUser(userLogado);
    }

    private MonthlySummaryResponseDTO mapToDTO(MonthlySummaryEntity entity) {
        Long groupId = entity.getGroup() != null ? entity.getGroup().getId() : null;
        return new MonthlySummaryResponseDTO(
                entity.getId(),
                entity.getMonth(),
                entity.getYear(),
                entity.getAverageCommunication(),
                entity.getAverageMobility(),
                entity.getAverageMemory(),
                entity.getCountAnimo(),
                entity.getCountFeliz(),
                entity.getCountApatia(),
                entity.getCountRaiva(),
                entity.getCountTriste(),
                entity.getCreatedAt(),
                groupId);
    }
}
package ajudavcapi.service.ai;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import ajudavcapi.domain.dto.activitylog.ActivityLogResponseDTO;
import ajudavcapi.domain.dto.calendarEvent.CalendarEventResponseDTO;
import ajudavcapi.domain.dto.calendarEvent.CreateCalendarEventDTO;
import ajudavcapi.domain.dto.weeklyProgress.WeeklyProgressResponseDTO;
import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.service.ActivityLogService;
import ajudavcapi.service.CalendarEventService;
import ajudavcapi.service.WeeklyProgressService;

public class CareAgentTools {

    private final UserEntity userLogado;
    private final CalendarEventService calendarEventService;
    private final ActivityLogService activityLogService;
    private final WeeklyProgressService weeklyProgressService;

    public CareAgentTools(
            UserEntity userLogado,
            CalendarEventService calendarEventService,
            ActivityLogService activityLogService,
            WeeklyProgressService weeklyProgressService) {
        this.userLogado = userLogado;
        this.calendarEventService = calendarEventService;
        this.activityLogService = activityLogService;
        this.weeklyProgressService = weeklyProgressService;
    }

    @Tool(description = "Cria um novo evento ou tarefa na agenda do grupo de cuidado (ex: medicamento, fisioterapia, consulta, atividade). Use somente quando o usuário pedir para agendar, criar ou adicionar um evento.")
    public String criarEventoAgenda(
            @ToolParam(description = "Título curto do evento") String title,
            @ToolParam(description = "Detalhes ou instruções do evento (opcional)") String description,
            @ToolParam(description = "Data e hora no formato ISO local yyyy-MM-ddTHH:mm:ss (deve ser no presente ou futuro)") String eventDateTimeIso,
            @ToolParam(description = "Categoria do evento, ex: MEDICATION, THERAPY, APPOINTMENT, ROUTINE") String eventCategory,
            @ToolParam(description = "Se true, atribui ao usuário atual; se false, deixa sem responsável") Boolean assignToCreator) {

        if (title == null || title.isBlank()) {
            return "Não foi possível criar o evento: informe um título.";
        }

        LocalDateTime parsedDateTime;
        try {
            parsedDateTime = LocalDateTime.parse(eventDateTimeIso.trim());
        } catch (Exception ex) {
            return "Não foi possível criar o evento: data/hora inválida ('" + eventDateTimeIso
                    + "'). Use o formato yyyy-MM-ddTHH:mm:ss.";
        }

        String category = (eventCategory != null && !eventCategory.isBlank())
                ? eventCategory.trim().toUpperCase()
                : "ROUTINE";

        CreateCalendarEventDTO dto = new CreateCalendarEventDTO(
                title.trim(),
                (description != null && !description.isBlank()) ? description.trim() : null,
                parsedDateTime,
                category,
                assignToCreator != null ? assignToCreator : Boolean.TRUE);

        try {
            CalendarEventResponseDTO created = calendarEventService.createEvent(dto, userLogado);
            return "Evento criado com sucesso: #" + created.id()
                    + " - '" + created.title() + "'"
                    + " em " + created.eventDateTime()
                    + " [categoria: " + created.eventCategory() + "].";
        } catch (Exception ex) {
            return "Não foi possível criar o evento: " + ex.getMessage();
        }
    }

    @Tool(description = "Consulta os registros recentes do diário e atividades do grupo de cuidado para responder perguntas sobre o que já aconteceu ou foi registrado.")
    public String consultarDiarioAtividades(
            @ToolParam(description = "Quantidade máxima de registros a retornar (entre 1 e 15, padrão 5)") Integer limit) {

        int maxItems = (limit == null || limit < 1) ? 5 : Math.min(limit, 15);

        try {
            List<ActivityLogResponseDTO> logs = activityLogService.getGroupLogs(userLogado);
            if (logs == null || logs.isEmpty()) {
                return "Nenhum registro encontrado no diário do grupo.";
            }

            return logs.stream()
                    .limit(maxItems)
                    .map(l -> "- [" + (l.status() != null ? l.status() : "REGISTRADO") + "] "
                            + l.title()
                            + (l.category() != null ? " (" + l.category() + ")" : "")
                            + (l.activityDate() != null ? " em " + l.activityDate() : "")
                            + (l.description() != null && !l.description().isBlank() ? ": " + l.description() : ""))
                    .collect(Collectors.joining("\n"));
        } catch (Exception ex) {
            return "Não foi possível consultar o diário: " + ex.getMessage();
        }
    }

    @Tool(description = "Consulta o histórico de progresso semanal do paciente (comunicação, mobilidade, memória e humor) para avaliar evolução ao longo das semanas.")
    public String consultarProgressoSemanal(
            @ToolParam(description = "Quantidade máxima de semanas a retornar (entre 1 e 8, padrão 3)") Integer limit) {

        int maxItems = (limit == null || limit < 1) ? 3 : Math.min(limit, 8);

        try {
            List<WeeklyProgressResponseDTO> history = weeklyProgressService.getGroupProgressHistory(userLogado);
            if (history == null || history.isEmpty()) {
                return "Nenhum registro de progresso semanal encontrado para o grupo.";
            }

            return history.stream()
                    .limit(maxItems)
                    .map(p -> "- Semana " + p.weekOfMonth() + " (" + p.month() + "/" + p.year() + "): "
                            + "Comunicação=" + p.communicationScore() + "/10, "
                            + "Mobilidade=" + p.mobilityScore() + "/10, "
                            + "Memória=" + p.memoryScore() + "/10, "
                            + "Tarefas concluídas=" + p.completedActivities() + "/" + p.plannedActivities()
                            + (p.description() != null && !p.description().isBlank() ? " | Obs: " + p.description() : ""))
                    .collect(Collectors.joining("\n"));
        } catch (Exception ex) {
            return "Não foi possível consultar o progresso semanal: " + ex.getMessage();
        }
    }
}
package ajudavcapi.service.ai;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import ajudavcapi.domain.entity.CalendarEventEntity;
import ajudavcapi.domain.entity.GroupEntity;
import ajudavcapi.domain.entity.GroupMemberEntity;
import ajudavcapi.domain.entity.PatientEntity;
import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.domain.entity.WeeklyProgressEntity;
import ajudavcapi.service.ActivityLogService;
import ajudavcapi.service.CalendarEventService;
import ajudavcapi.service.WeeklyProgressService;
import ajudavcapi.service.store.CareStore;
import reactor.core.publisher.Flux;
import reactor.util.retry.Retry;

@Service
public class CareAiAgentService {

    private static final Logger log = LoggerFactory.getLogger(CareAiAgentService.class);

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;
    private final CareStore careStore;
    private final CalendarEventService calendarEventService;
    private final ActivityLogService activityLogService;
    private final WeeklyProgressService weeklyProgressService;

    public CareAiAgentService(
            ChatClient.Builder builder,
            CareStore careStore,
            CalendarEventService calendarEventService,
            ActivityLogService activityLogService,
            WeeklyProgressService weeklyProgressService) {
        this.careStore = careStore;
        this.calendarEventService = calendarEventService;
        this.activityLogService = activityLogService;
        this.weeklyProgressService = weeklyProgressService;
        this.chatMemory = MessageWindowChatMemory.builder()
                .maxMessages(20)
                .build();

        this.chatClient = builder
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(chatMemory).build())
                .defaultSystem(new ClassPathResource("ai/default-system-context.txt"))
                .build();
    }

    private CareAgentTools toolsFor(UserEntity userLogado) {
        return new CareAgentTools(
                userLogado,
                calendarEventService,
                activityLogService,
                weeklyProgressService);
    }

    public Flux<String> streamGeneralReply(String prompt, String conversationId, UserEntity userLogado) {
        String scopedConversationId = buildMemoryKey(userLogado, null, conversationId);

        return chatClient.prompt()
                .user(prompt)
                .advisors(advisor -> advisor.param(ChatMemory.CONVERSATION_ID, scopedConversationId))
                .stream()
                .content()
                .retryWhen(transientOllamaRetry())
                .onErrorResume(ex -> handleStreamError("general", scopedConversationId, ex));
    }

    public ChatResponse askBySpecialtyArea(String area, String conversationId, UserEntity userLogado) {
        String scopedConversationId = buildMemoryKey(userLogado, null, conversationId);

        PromptTemplate template = new PromptTemplate(
                """
                        Quero ajudar um paciente que sofreu de AVC, com os meus conhecimentos em {area}, como posso ajudá-lo ou auxiliá-la de forma segura e prática no dia a dia?
                        """);
        template.add("area", area);

        return chatClient.prompt(template.create())
                .advisors(advisor -> advisor.param(ChatMemory.CONVERSATION_ID, scopedConversationId))
                .call()
                .chatResponse();
    }

    public Flux<String> streamGroupContextReply(
            UserEntity userLogado,
            String prompt,
            String conversationId) {

        GroupEntity group = resolveUserGroup(userLogado);
        String scopedConversationId = buildMemoryKey(userLogado, group, conversationId);
        String enrichedPrompt = buildEnrichedGroupPrompt(userLogado, group, prompt);

        return chatClient.prompt()
                .user(enrichedPrompt)
                .tools(toolsFor(userLogado))
                .advisors(advisor -> advisor.param(ChatMemory.CONVERSATION_ID, scopedConversationId))
                .stream()
                .content()
                .retryWhen(transientOllamaRetry())
                .onErrorResume(ex -> handleStreamError("group", scopedConversationId, ex));
    }

    private String buildEnrichedGroupPrompt(
            UserEntity userLogado,
            GroupEntity group,
            String prompt) {

        String safePrompt = (prompt != null && !prompt.isBlank())
                ? prompt.trim()
                : "Resuma o estado atual do grupo, da agenda e do cuidado.";

        String contextSummary = buildGroupContextSummary(userLogado, group);
        String referenceNow = LocalDateTime.now().withNano(0).toString();

        return """
                Data e hora atual de referência: %s
                Contexto atual do grupo e do cuidado (use apenas como referência):
                %s

                Diretriz clínica e de ferramentas:
                - Seja claro, empático e objetivo em português do Brasil.
                - Use as ferramentas disponíveis apenas quando necessário para consultar o diário/progresso ou criar eventos solicitados na agenda.
                - Ao criar eventos, use datas ISO locais no formato yyyy-MM-ddTHH:mm:ss a partir da data e hora de referência.
                - Não faça diagnóstico médico; em sinais agudos de AVC/AIT ou emergência, oriente procurar atendimento de urgência imediatamente.

                Pergunta do usuário:
                %s
                """.formatted(referenceNow, contextSummary, safePrompt);
    }

    private GroupEntity resolveUserGroup(UserEntity userLogado) {
        if (userLogado == null) {
            return null;
        }
        if (userLogado.getGroup() != null) {
            return userLogado.getGroup();
        }
        return careStore.findGroupByUser(userLogado).orElse(null);
    }

    private String buildMemoryKey(UserEntity user, GroupEntity group, String conversationId) {
        String userPart = (user != null && user.getEmail() != null && !user.getEmail().isBlank())
                ? user.getEmail().trim().toLowerCase()
                : "anon";
        String groupPart = (group != null && group.getId() != null)
                ? "g" + group.getId()
                : "g0";
        String convPart = (conversationId != null && !conversationId.isBlank())
                ? conversationId.trim()
                : "default";

        return userPart + ":" + groupPart + ":" + convPart;
    }

    private String buildGroupContextSummary(UserEntity userLogado, GroupEntity group) {
        String nomeUsuario = (userLogado != null && userLogado.getName() != null && !userLogado.getName().isBlank())
                ? userLogado.getName()
                : "Usuário";

        if (group == null) {
            return """
                    Usuário: %s
                    Grupo: Nenhum grupo associado no momento.
                    """.formatted(nomeUsuario);
        }

        String papelNoGrupo = resolveMemberRole(group, userLogado);
        PatientEntity patient = group.getPatient();
        boolean selfManaged = patient != null && patient.getUser() != null;

        String nomePaciente = (patient != null && patient.getName() != null && !patient.getName().isBlank())
                ? patient.getName()
                : "Não informado";

        String descricao = (patient != null && patient.getImportantDescription() != null
                && !patient.getImportantDescription().isBlank())
                        ? patient.getImportantDescription()
                        : "Sem observações registradas";

        String strokesText = "Nenhum";
        if (patient != null && patient.getStrokes() != null && !patient.getStrokes().isEmpty()) {
            strokesText = patient.getStrokes().stream()
                    .filter(s -> s != null && s.getStrokeType() != null)
                    .map(s -> s.getStrokeDate() != null
                            ? s.getStrokeType() + " (" + s.getStrokeDate() + ")"
                            : s.getStrokeType().toString())
                    .collect(Collectors.joining(", "));
            if (strokesText.isBlank()) {
                strokesText = "Nenhum";
            }
        }

        String diseasesText = "Nenhuma";
        if (patient != null && patient.getDiseases() != null && !patient.getDiseases().isEmpty()) {
            diseasesText = patient.getDiseases().stream()
                    .filter(d -> d != null && d.getType() != null)
                    .map(d -> d.getType().toString())
                    .collect(Collectors.joining(", "));
            if (diseasesText.isBlank()) {
                diseasesText = "Nenhuma";
            }
        }

        String upcomingEventsText = formatUpcomingEvents(group.getId());
        String latestProgressText = formatLatestProgress(group.getId());

        return """
                Usuário: %s (papel no grupo: %s)
                Grupo: %s (autogestão do paciente: %s)
                Paciente: %s
                Observações importantes: %s
                Histórico de AVC/AIT: %s
                Condições associadas: %s
                Próximos eventos da agenda: %s
                Último progresso semanal: %s
                """.formatted(
                nomeUsuario,
                papelNoGrupo,
                group.getName(),
                selfManaged ? "Sim" : "Não",
                nomePaciente,
                descricao,
                strokesText,
                diseasesText,
                upcomingEventsText,
                latestProgressText);
    }

    private String resolveMemberRole(GroupEntity group, UserEntity user) {
        if (user == null) {
            return "DESCONHECIDO";
        }
        if (group.getLeader() != null && sameIdentity(group.getLeader(), user)) {
            return "LEADER";
        }
        return careStore.getMembersOfGroup(group.getId()).stream()
                .filter(m -> sameIdentity(m.getUser(), user))
                .map(GroupMemberEntity::getRole)
                .filter(r -> r != null)
                .map(Enum::name)
                .findFirst()
                .orElse(user.getRole() != null ? user.getRole().name() : "MEMBER");
    }

    private boolean sameIdentity(UserEntity a, UserEntity b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.getEmail() != null && b.getEmail() != null) {
            return a.getEmail().trim().equalsIgnoreCase(b.getEmail().trim());
        }
        return a.getId() != null && a.getId().equals(b.getId());
    }

    private String formatUpcomingEvents(Long groupId) {
        if (groupId == null) {
            return "Nenhum";
        }
        LocalDateTime now = LocalDateTime.now();
        List<CalendarEventEntity> pending = careStore.getEventsByGroup(groupId).stream()
                .filter(e -> e != null && !e.isCompleted())
                .filter(e -> e.getEventDateTime() == null || !e.getEventDateTime().isBefore(now.minusHours(1)))
                .limit(5)
                .toList();

        if (pending.isEmpty()) {
            return "Nenhum evento pendente próximo";
        }

        return pending.stream()
                .map(e -> {
                    String cat = e.getEventCategory() != null ? "[" + e.getEventCategory() + "] " : "";
                    String when = e.getEventDateTime() != null ? " em " + e.getEventDateTime() : "";
                    return cat + e.getTitle() + when;
                })
                .collect(Collectors.joining("; "));
    }

    private String formatLatestProgress(Long groupId) {
        if (groupId == null) {
            return "Sem registros";
        }
        List<WeeklyProgressEntity> list = careStore.getWeeklyProgressByGroup(groupId);
        if (list == null || list.isEmpty()) {
            return "Sem registros";
        }

        WeeklyProgressEntity latest = list.get(0);
        return "Comunicação %s/10, Mobilidade %s/10, Memória %s/10 (Semana %s, %s/%s)".formatted(
                latest.getCommunicationScore(),
                latest.getMobilityScore(),
                latest.getMemoryScore(),
                latest.getWeekOfMonth(),
                latest.getMonth(),
                latest.getYear());
    }

    private Retry transientOllamaRetry() {
        return Retry.backoff(2, Duration.ofSeconds(2))
                .maxBackoff(Duration.ofSeconds(5))
                .filter(error -> {
                    Throwable cause = error;
                    while (cause.getCause() != null) {
                        cause = cause.getCause();
                    }
                    String msg = cause.getMessage();
                    return msg != null && (msg.contains("503")
                            || msg.contains("high demand")
                            || msg.toLowerCase().contains("timed out")
                            || msg.toLowerCase().contains("connection refused"));
                });
    }

    private Flux<String> handleStreamError(String mode, String memoryKey, Throwable ex) {
        log.warn("Falha no streaming do agente AI [mode={}, key={}]: {}", mode, memoryKey, ex.getMessage());
        return Flux.just(
                "\n\nNão foi possível concluir a resposta do assistente no momento. "
                        + "Verifique se o serviço de IA (Ollama) está ativo e tente novamente em instantes.");
    }

}
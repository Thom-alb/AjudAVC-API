package ajudavcapi.controller;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ajudavcapi.domain.entity.UserEntity;
import reactor.core.publisher.Flux;
import reactor.util.retry.Retry;

@RestController
@RequestMapping("/ai")
public class OllamaController {

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;

    public OllamaController(ChatClient.Builder builder) {

        this.chatMemory = MessageWindowChatMemory.builder()
                .maxMessages(20)
                .build();

        this.chatClient = builder
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(chatMemory).build()
                )
                .defaultSystem(new ClassPathResource("ai/default-system-context.txt"))
                .build();
    }

    @GetMapping
    public Flux<String> getResposta(@RequestParam String prompt, @RequestParam String conversationId) {
        return chatClient.prompt().user(prompt).advisors(advisor -> advisor.param(ChatMemory.CONVERSATION_ID, conversationId)).stream().content()
                .retryWhen(
                        Retry.backoff(2, Duration.ofSeconds(2))
                                .maxBackoff(Duration.ofSeconds(5))
                                .filter(error -> {
                                    Throwable cause = error;

                                    while (cause.getCause() != null) {
                                        cause = cause.getCause();
                                    }

                                    return cause.getMessage() != null
                                            && (cause.getMessage().contains("503")
                                            || cause.getMessage().contains("high demand"));
                                })
                );
    }

    @GetMapping("/area")
    public ResponseEntity<ChatResponse> getModa(@RequestParam String prompt, @RequestParam String conversationId) {
        PromptTemplate template = new PromptTemplate("""
            Quero ajudar um paciente que sofreu de AVC, com os meus conhecimentos em {area} como posso ajudá-la?
                """);

        template.add("area", prompt);

        return ResponseEntity.ok(chatClient.prompt(template.create()).call().chatResponse());
    }

    @GetMapping( value = "/grupo")
    public Flux<String> getEstadoPaciente(@AuthenticationPrincipal UserEntity userLogado, @RequestParam String prompt, @RequestParam String conversationId) {
        String nomePaciente = userLogado.getGroup().getPatient().getName();
        String descricao = userLogado.getGroup().getPatient().getImportantDescription();
        List<String> strokes = new ArrayList<>();
        List<String> diseases = new ArrayList<>();
        userLogado.getGroup().getPatient().getStrokes().stream().forEach(e -> strokes.add(e.getStrokeType().toString()));
        userLogado.getGroup().getPatient().getDiseases().stream().forEach(e -> strokes.add(e.getType().toString()));

        var info = """
        Informações do usuário:
        Nome: %s

            Informações do paciente:
            nome: %s
            Descrição: %s
            Acidentes: %s
            Doenças: %s
        """.formatted(userLogado.getName(), nomePaciente, descricao, strokes.toString(), diseases.toString());

        return chatClient.prompt()
                .user("""
                Dados de referencia:
                %s

                pergunta do usuario: %s
                """.formatted(info)).stream().content();
    }

}

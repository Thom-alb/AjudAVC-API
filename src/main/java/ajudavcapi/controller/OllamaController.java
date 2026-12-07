package ajudavcapi.controller;

import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.service.ai.CareAiAgentService;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/ai")
@RequiredArgsConstructor
public class OllamaController {

    private final CareAiAgentService careAiAgentService;

    @GetMapping
    public Flux<String> getResposta(
            @RequestParam String prompt,
            @RequestParam String conversationId,
            @AuthenticationPrincipal UserEntity userLogado) {

        return careAiAgentService.streamGeneralReply(prompt, conversationId, userLogado);
    }

    @GetMapping("/area")
    public ResponseEntity<ChatResponse> getModa(
            @RequestParam String prompt,
            @RequestParam String conversationId,
            @AuthenticationPrincipal UserEntity userLogado) {

        return ResponseEntity.ok(careAiAgentService.askBySpecialtyArea(prompt, conversationId, userLogado));
    }

    @GetMapping("/grupo")
    public Flux<String> getEstadoPaciente(
            @AuthenticationPrincipal UserEntity userLogado,
            @RequestParam String prompt,
            @RequestParam String conversationId) {

        return careAiAgentService.streamGroupContextReply(userLogado, prompt, conversationId);
    }
}
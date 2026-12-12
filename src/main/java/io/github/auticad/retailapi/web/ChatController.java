package io.github.auticad.retailapi.web;

import io.github.auticad.retailapi.ai.ChatService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Voci 19 e 21. La quota (20 domande al giorno per utente) è contata dal server, non dal browser. */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    public record AskRequest(@NotBlank @Size(max = 2000) String question, String conversationId) {
    }

    public record MemoryEntry(String key, String value) {
    }

    private final ChatService chat;
    private final JdbcClient jdbc;

    public ChatController(ChatService chat, JdbcClient jdbc) {
        this.chat = chat;
        this.jdbc = jdbc;
    }

    @PostMapping("/agent")
    public ChatService.Reply agent(@Valid @RequestBody AskRequest request, Authentication auth) {
        return chat.ask(auth.getName(), ChatService.Mode.AGENT, request.conversationId(), request.question());
    }

    @PostMapping("/assistant")
    public ChatService.Reply assistant(@Valid @RequestBody AskRequest request, Authentication auth) {
        return chat.ask(auth.getName(), ChatService.Mode.ASSISTANT, request.conversationId(), request.question());
    }

    @GetMapping("/quota")
    public Map<String, Integer> quota(Authentication auth) {
        return Map.of("remaining", chat.remaining(auth.getName()));
    }

    /** Le preferenze che l'agente ha memorizzato per l'utente: visibili e cancellabili da lui. */
    @GetMapping("/memory")
    public List<MemoryEntry> memory(Authentication auth) {
        return jdbc.sql("SELECT mem_key, mem_value FROM agent_memory WHERE username = :u AND (expires_at IS NULL OR expires_at > now()) ORDER BY mem_key")
                .param("u", auth.getName()).query((rs, n) -> new MemoryEntry(rs.getString(1), rs.getString(2))).list();
    }

    @DeleteMapping("/memory/{key}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void forget(@PathVariable String key, Authentication auth) {
        jdbc.sql("DELETE FROM agent_memory WHERE username = :u AND mem_key = :k").param("u", auth.getName()).param("k", key).update();
    }
}

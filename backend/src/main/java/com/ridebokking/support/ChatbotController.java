package com.ridebokking.support;

import com.ridebokking.security.CurrentUser;
import com.ridebokking.support.ChatbotService.ChatReply;
import com.ridebokking.support.SupportEntities.ChatbotIntent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
public class ChatbotController {

    private final ChatbotService service;

    public ChatbotController(ChatbotService service) {
        this.service = service;
    }

    public record AskRequest(@NotBlank @Size(max = 500) String message, String role, String language) {}
    public record IntentRequest(@NotBlank String role, @NotBlank @Size(max = 40) String topic, @NotBlank String languageCode,
                                @NotBlank @Size(max = 1000) String keywords, @NotBlank @Size(max = 4000) String answer,
                                Boolean active, Integer sortOrder, @NotBlank String reason) {}
    public record ReasonRequest(@NotBlank String reason) {}

    @PostMapping("/api/chatbot/ask")
    public ChatReply ask(@Valid @RequestBody AskRequest r) {
        return service.ask(CurrentUser.require(), r.role(), r.language(), r.message());
    }

    @GetMapping("/api/chatbot/topics")
    public List<ChatbotIntent> topics(@RequestParam(required = false) String role, @RequestParam(required = false) String language) {
        return service.topics(CurrentUser.require(), role, language);
    }

    // ---------- Admin: Chatbot Management ----------

    @GetMapping("/api/admin/chatbot/intents")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public List<ChatbotIntent> list() { return service.all(); }

    @PostMapping("/api/admin/chatbot/intents")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ChatbotIntent create(@Valid @RequestBody IntentRequest r) {
        return service.save(null, r.role(), r.topic(), r.languageCode(), r.keywords(), r.answer(), r.active(), r.sortOrder(), CurrentUser.id(), r.reason());
    }

    @PutMapping("/api/admin/chatbot/intents/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ChatbotIntent update(@PathVariable Long id, @Valid @RequestBody IntentRequest r) {
        return service.save(id, r.role(), r.topic(), r.languageCode(), r.keywords(), r.answer(), r.active(), r.sortOrder(), CurrentUser.id(), r.reason());
    }

    @DeleteMapping("/api/admin/chatbot/intents/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Boolean> delete(@PathVariable Long id, @Valid @RequestBody ReasonRequest r) {
        service.delete(id, CurrentUser.id(), r.reason());
        return Map.of("ok", true);
    }
}

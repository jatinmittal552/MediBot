package com.example.hospital_assistant.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.hospital_assistant.model.AuditLog;
import com.example.hospital_assistant.model.ChatHistoryEntry;
import com.example.hospital_assistant.model.RequestModel;
import com.example.hospital_assistant.service.AssistantService;

import reactor.core.publisher.Flux;

@RestController
@CrossOrigin
@RequestMapping("/ai")
public class AssistantController {

	private final AssistantService assistantService;

	public AssistantController(AssistantService assistantService) {
		this.assistantService = assistantService;
	}

	@PostMapping("/ingest")
	public ResponseEntity<String> loadResource() {
		String response = assistantService.loadResource();
		return ResponseEntity.ok(response);
	}

	@PostMapping("/chat/sync")
	public ResponseEntity<?> chatSync(@RequestBody RequestModel request) {
		if (request.getMessage() == null || request.getMessage().isBlank()) {
			return ResponseEntity.badRequest().body("Please provide a valid message");
		}
		if (request.getSessionId() == null || request.getSessionId().isBlank()) {
			return ResponseEntity.badRequest().body("Please provide a valid sessionId");
		}
		Map<String, Object> response = assistantService.chat_sync(request.getMessage(), request.getSessionId(),
				request.getFilters());
		System.out.println("[Answersssssss: ]"+response.get("answer"));

		return ResponseEntity.ok(response);
	}

	@PostMapping(value = "/chat/async", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public Flux<String> chatAsync(@RequestBody RequestModel request) {
		if (request.getMessage() == null || request.getMessage().isBlank()) {
			return Flux.just("Please provide a valid message");
		}
		if (request.getSessionId() == null || request.getSessionId().isBlank()) {
			return Flux.just("Please provide a valid sessionId");
		}
		return assistantService.chat_async(request.getMessage(), request.getSessionId(), request.getFilters());
	}

	@GetMapping("/audit/{workflowId}")
	public ResponseEntity<?> audit(@PathVariable String workflowId) {
		List<AuditLog> response = assistantService.getAuditLog(workflowId);
		if (response == null) {
			return ResponseEntity.notFound().build();
		}
		return ResponseEntity.ok(response);
	}

	@GetMapping("/history/{chatId}")
	public ResponseEntity<List<ChatHistoryEntry>> history(@PathVariable String chatId) {
		List<ChatHistoryEntry> response = assistantService.getChatHistory(chatId);
		return ResponseEntity.ok(response);
	}

	@GetMapping("/history")
	public ResponseEntity<List<ChatHistoryEntry>> allHistory() {
		List<ChatHistoryEntry> response = assistantService.getAllChatHistory();
		return ResponseEntity.ok(response);
	}
}

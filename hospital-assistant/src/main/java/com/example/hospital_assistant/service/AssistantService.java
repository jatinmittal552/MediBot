package com.example.hospital_assistant.service;

import com.example.hospital_assistant.model.AuditLog;
import com.example.hospital_assistant.model.ChatHistoryEntry;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.model.transformer.KeywordMetadataEnricher;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.preretrieval.query.expansion.MultiQueryExpander;
import org.springframework.ai.rag.preretrieval.query.transformation.CompressionQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.RewriteQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.TranslationQueryTransformer;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.transformer.splitter.TextSplitter;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionTextParser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import reactor.core.publisher.Flux;

@Service
public class AssistantService {

	private final ChatClient chatClient;
	private final VectorStore vectorStore;
	private final ChatModel chatModel;
	private final ChatMemory chatMemory;
	private final JdbcTemplate jdbcTemplate;
	private final ObjectMapper objectMapper;

	@Value("classpath:/hospital-kb/*.pdf")
	private Resource[] pdfs;

	@Value("classpath:system_prompt")
	private Resource systemPrompt;

//	private final Map<String, List<AuditLog>> auditLogStore = new ConcurrentHashMap<>();

	private static final Map<String, String> HOSPITAL_TERMINOLOGY_MAP = Map.ofEntries(
		Map.entry("chest pain", "chest pain cardiac emergency triage"),
		Map.entry("breathing problem", "shortness of breath respiratory distress"),
		Map.entry("can't breathe", "difficulty breathing respiratory emergency"),
		Map.entry("heart attack", "myocardial infarction cardiac emergency"),
		Map.entry("stomach pain", "abdominal pain gastric discomfort indigestion"),
		Map.entry("head hurts", "headache neurological symptom"),
		Map.entry("feeling dizzy", "dizziness vertigo lightheadedness"),
		Map.entry("fever", "fever elevated temperature infection symptom"),
		Map.entry("ER", "Emergency Room emergency department"),
		Map.entry("ICU", "Intensive Care Unit critical care"),
		Map.entry("OPD", "Outpatient Department outpatient clinic"),
		Map.entry("ENT", "Ear Nose Throat otolaryngology"),
		Map.entry("OB-GYN", "Obstetrics Gynecology maternity"),
		Map.entry("ortho", "orthopedics bone joint surgery"),
		Map.entry("cardio", "cardiology heart department"),
		Map.entry("neuro", "neurology brain nervous system"),
		Map.entry("appointment", "appointment booking schedule referral"),
		Map.entry("visiting hours", "visiting hours visitor policy timings"),
		Map.entry("discharge", "discharge process checkout release"),
		Map.entry("admit", "admission inpatient registration"),
		Map.entry("referral", "referral specialist transfer"),
		Map.entry("insurance", "insurance coverage eligibility claims policy"),
		Map.entry("cashless", "cashless treatment insurance network hospital"),
		Map.entry("TPA", "Third Party Administrator insurance claims"),
		Map.entry("copay", "copayment insurance out-of-pocket"),
		Map.entry("MRI", "MRI scan magnetic resonance imaging diagnostic"),
		Map.entry("CT scan", "CT scan computed tomography diagnostic imaging"),
		Map.entry("parking", "parking facility vehicle directions"),
		Map.entry("pharmacy", "pharmacy medication dispensary"),
		Map.entry("lab", "laboratory diagnostic tests pathology"),
		Map.entry("blood test", "blood test laboratory pathology sample"),
		Map.entry("X-ray", "X-ray radiology imaging department"),
		Map.entry("my records", "medical records patient data health information"),
		Map.entry("privacy", "privacy PHI data protection confidentiality"),
		Map.entry("dard|dukh", "pain symptom (Hindi)"),
		Map.entry("bukhar", "fever temperature (Hindi)"),
		Map.entry("sans|saans", "breathing respiratory (Hindi)"),
		Map.entry("novu|noovu", "pain symptom (Kannada)"),
		Map.entry("jwara", "fever temperature (Kannada)")
	);

	public AssistantService(ChatClient.Builder chatClient, VectorStore vectorStore, ChatModel chatModel,
			JdbcTemplate jdbcTemplate) {
		this.chatClient = chatClient.defaultAdvisors(new SimpleLoggerAdvisor()).build();
		this.vectorStore = vectorStore;
		this.chatModel = chatModel;
		this.chatMemory = MessageWindowChatMemory.builder().build();
		this.jdbcTemplate = jdbcTemplate;
		this.objectMapper = new ObjectMapper();
		initializeChatHistoryTable();
		initializeAuditLogTable();
	}

	public String loadResource() {
		try {
			List<Document> allDocs = new ArrayList<>();
			Map<String, List<String>> manualKeywords = Map.of("Facility_and_Equipment_Troubleshooting_SOP.md.pdf",
					List.of("facility", "equipment", "troubleshooting", "maintenance", "support"),
					"Insurance_Coverage_and_Eligibility_Rules.md.pdf",
					List.of("insurance", "coverage", "eligibility", "claims", "policy"),
					"KB_Department_Directory_and_Services.md.pdf",
					List.of("department", "directory", "services", "locations", "contacts"),
					"Privacy_PHI_and_Data_Handling_Standard.md.pdf",
					List.of("privacy", "PHI", "data", "handling", "security"),
					"RAG_System_and_Query_Transformation_Policy.md.pdf",
					List.of("RAG", "retrieval", "augmentation", "query", "transformation", "policy"),
					"RAI_Safety_Guardrails_and_Moderation_Policy.md.pdf",
					List.of("safety", "guardrails", "moderation", "policy", "compliance"),
					"SOP_Appointment_and_Referral_Processes.md.pdf",
					List.of("appointment", "referral", "process", "booking", "schedule"),
					"SOP_Hospital_Navigation_and_Visiting_Hours.md.pdf",
					List.of("navigation", "visiting hours", "hospital", "directions", "map"),
					"Tool_Schemas_Agent_Workflows_and_API_Contracts.md.pdf",
					List.of("tool", "schema", "agent", "workflow", "API", "contract"),
					"Triage_Guidelines_and_Emergency_Routing.md.pdf",
					List.of("triage", "guidelines", "emergency", "routing", "symptom"));

			for (Resource pdf : pdfs) {
				PagePdfDocumentReader reader = new PagePdfDocumentReader(pdf);
				List<Document> docs = reader.get();
				String filename = pdf.getFilename();
				List<String> keywords = manualKeywords.getOrDefault(filename, List.of());
				for (Document doc : docs) {
					doc.getMetadata().put("source", filename);
					if (doc.getMetadata().containsKey("page_number")) {
						doc.getMetadata().put("page", doc.getMetadata().get("page_number").toString());
					}
					doc.getMetadata().put("excerpt_keywords", String.join(", ", keywords));
				}
				allDocs.addAll(docs);
			}

			TextSplitter textSplitter = new TokenTextSplitter();
			List<Document> chunks = textSplitter.apply(allDocs);
//			chunks = KeywordMetadataEnricher.builder(chatModel).keywordCount(5).build().apply(chunks);
			vectorStore.add(chunks);

			return "Successfully ingested " + chunks.size() + " document chunks from " + pdfs.length + " PDFs.";
		} catch (Exception e) {
			return "Failed to ingest documents: " + e.getClass().getSimpleName() + ": " + e.getMessage();
		}
	}

	public Map<String, Object> chat_sync(String userPrompt, String chatId, Map<String, String> filters) {
		appendChatHistory(chatId, "user", userPrompt);

		List<Document> capturedDocs = Collections.synchronizedList(new ArrayList<>());
		DocumentRetriever capturingRetriever = buildCapturingRetriever(filters, capturedDocs);
		Advisor ragAdvisor = buildRagAdvisor(capturingRetriever);

		String answer = chatClient.prompt().system(systemPrompt).user(userPrompt)
				.advisors(ragAdvisor, MessageChatMemoryAdvisor.builder(chatMemory).conversationId(chatId).build())
				.call().content();

		// Enrich captured docs with LLM-extracted keywords for richer citations/audit
		if (!capturedDocs.isEmpty()) {
			KeywordMetadataEnricher keywordEnricher = KeywordMetadataEnricher.builder(chatModel)
					.keywordCount(5).build();
			keywordEnricher.apply(capturedDocs);
		}

		String citations = buildCitationString(capturedDocs);
		appendChatHistory(chatId, "assistant", answer);
		AuditLog audit = buildAuditLog(chatId, userPrompt, filters, capturedDocs, answer);
//		auditLogStore.computeIfAbsent(chatId, k -> new ArrayList<>()).add(audit);
		appendAuditLog(audit);
		System.out.println("[Answer: ]"+answer);
		return Map.of("answer", answer, "sources", citations);
	}

	public Flux<String> chat_async(String userPrompt, String chatId, Map<String, String> filters) {
		appendChatHistory(chatId, "user", userPrompt);

		List<Document> capturedDocs = Collections.synchronizedList(new ArrayList<>());
		DocumentRetriever capturingRetriever = buildCapturingRetriever(filters, capturedDocs);
		Advisor ragAdvisor = buildRagAdvisor(capturingRetriever);

		StringBuilder fullResponse = new StringBuilder();

		Flux<String> answerStream = chatClient.prompt().system(systemPrompt).user(userPrompt)
				.advisors(ragAdvisor, MessageChatMemoryAdvisor.builder(chatMemory).conversationId(chatId).build())
				.stream().content().doOnNext(token -> fullResponse.append(token)).doFinally(signal -> {
					appendChatHistory(chatId, "assistant", fullResponse.toString());
					AuditLog audit = buildAuditLog(chatId, userPrompt, filters, capturedDocs, fullResponse.toString());
//					auditLogStore.computeIfAbsent(chatId, k -> new ArrayList<>()).add(audit);
					appendAuditLog(audit);

				});

		Flux<String> citationStream = Flux.defer(() -> {
			String citations = buildCitationString(capturedDocs);
			if (citations.isBlank()) {
				return Flux.empty();
			}
			return Flux.just("\n\n---\nSources:\n" + citations);
		});

		return Flux.concat(answerStream, citationStream);
	}

	public List<AuditLog> getAuditLog(String workflowId) {
		List<AuditLog> persistedLogs = jdbcTemplate.query(
				"SELECT workflow_id, user_query, rewritten_query, applied_filters, retrieved_documents, response, citations, created_at FROM audit_log WHERE workflow_id = ? ORDER BY id ASC",
				(rs, rowNum) -> {
					AuditLog audit = new AuditLog();
					audit.workflowId = rs.getString("workflow_id");
					audit.userQuery = rs.getString("user_query");
					audit.rewrittenQuery = rs.getString("rewritten_query");
					audit.response = rs.getString("response");
					audit.timestamp = rs.getTimestamp("created_at").toInstant();
					audit.appliedFilters = readMapFromJson(rs.getString("applied_filters"));
					audit.retrievedDocuments = readRetrievedDocumentsFromJson(rs.getString("retrieved_documents"));
					audit.citations = readStringListFromJson(rs.getString("citations"));
					return audit;
				},
				workflowId);

		if (!persistedLogs.isEmpty()) {
			return persistedLogs;
		}

		return null;
//		return auditLogStore.get(workflowId);
	}

	
	public List<ChatHistoryEntry> getAllChatHistory() {
	    return jdbcTemplate.query(
	            "SELECT chat_id, role, content, created_at FROM chat_history ORDER BY chat_id ASC, id ASC",
	            (rs, rowNum) -> new ChatHistoryEntry(
	                    rs.getString("chat_id"),
	                    rs.getString("role"),
	                    rs.getString("content"),
	                    rs.getTimestamp("created_at").toInstant()));
	}
	
	public List<ChatHistoryEntry> getChatHistory(String chatId) {
		return jdbcTemplate.query(
				"SELECT role, content, created_at FROM chat_history WHERE chat_id = ? ORDER BY id ASC",
				(rs, rowNum) -> new ChatHistoryEntry(
						rs.getString("role"),
						rs.getString("content"),
						rs.getTimestamp("created_at").toInstant()),
				chatId);
	}

	private void appendChatHistory(String chatId, String role, String content) {
		jdbcTemplate.update(
				"INSERT INTO chat_history (chat_id, role, content, created_at) VALUES (?, ?, ?, ?)",
				chatId,
				role,
				content,
				Timestamp.from(Instant.now()));
	}

	private void initializeChatHistoryTable() {
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS chat_history (
					id BIGINT NOT NULL AUTO_INCREMENT,
					chat_id VARCHAR(255) NOT NULL,
					role VARCHAR(20) NOT NULL,
					content LONGTEXT NOT NULL,
					created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
					PRIMARY KEY (id),
					INDEX idx_chat_history_chat_id_id (chat_id, id)
				)
				""");
	}

	private void initializeAuditLogTable() {
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS audit_log (
					id BIGINT NOT NULL AUTO_INCREMENT,
					workflow_id VARCHAR(255) NOT NULL,
					user_query LONGTEXT,
					rewritten_query LONGTEXT,
					applied_filters LONGTEXT,
					retrieved_documents LONGTEXT,
					response LONGTEXT,
					citations LONGTEXT,
					created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
					PRIMARY KEY (id),
					INDEX idx_audit_log_workflow_id_id (workflow_id, id)
				)
				""");
	}

	private void appendAuditLog(AuditLog audit) {
		jdbcTemplate.update(
				"INSERT INTO audit_log (workflow_id, user_query, rewritten_query, applied_filters, retrieved_documents, response, citations, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
				audit.workflowId,
				audit.userQuery,
				audit.rewrittenQuery,
				writeJson(audit.appliedFilters),
				writeJson(audit.retrievedDocuments),
				audit.response,
				writeJson(audit.citations),
				Timestamp.from(audit.timestamp));
	}

	private String writeJson(Object value) {
		try {
			return objectMapper.writeValueAsString(value != null ? value : Map.of());
		} catch (JsonProcessingException e) {
			return "{}";
		}
	}

	private Map<String, String> readMapFromJson(String json) {
		if (json == null || json.isBlank()) {
			return Map.of();
		}
		try {
			return objectMapper.readValue(json, new TypeReference<Map<String, String>>() {
			});
		} catch (JsonProcessingException e) {
			return Map.of();
		}
	}

	private List<AuditLog.RetrievedDocument> readRetrievedDocumentsFromJson(String json) {
		if (json == null || json.isBlank()) {
			return List.of();
		}
		try {
			return objectMapper.readValue(json, new TypeReference<List<AuditLog.RetrievedDocument>>() {
			});
		} catch (JsonProcessingException e) {
			return List.of();
		}
	}

	private List<String> readStringListFromJson(String json) {
		if (json == null || json.isBlank()) {
			return List.of();
		}
		try {
			return objectMapper.readValue(json, new TypeReference<List<String>>() {
			});
		} catch (JsonProcessingException e) {
			return List.of();
		}
	}


	private DocumentRetriever buildCapturingRetriever(Map<String, String> filters, List<Document> capturedDocs) {

		VectorStoreDocumentRetriever.Builder retrieverBuilder = VectorStoreDocumentRetriever.builder()
				.vectorStore(vectorStore).topK(10).similarityThreshold(0.6);

		if (filters != null && !filters.isEmpty()) {
			String filterExpression = filters.entrySet().stream()
					.map(entry -> entry.getKey() + " == '" + entry.getValue() + "'")
					.collect(Collectors.joining(" AND "));
			FilterExpressionTextParser parser = new FilterExpressionTextParser();
			Filter.Expression filterExpressionObj = parser.parse(filterExpression);
			if (filterExpressionObj != null) {
				retrieverBuilder.filterExpression(filterExpressionObj);
			}
		}

		DocumentRetriever baseRetriever = retrieverBuilder.build();

		return query -> {
			
			System.out.println("[Query]: "+query);
			List<Document> docs = baseRetriever.retrieve(query);
			System.out.println("[Size of docs]: "+docs.size());
			List<Document> filtered = docs.stream().filter(doc -> doc.getText() != null && doc.getText().length() >= 50)
					.limit(5).toList();
			capturedDocs.addAll(filtered);
			return filtered;
		};
	}

	private Advisor buildRagAdvisor(DocumentRetriever retriever) {

		QueryTransformer hospitalTerminologyTransformer = buildHospitalTerminologyTransformer();

		RewriteQueryTransformer rewriteTransformer = RewriteQueryTransformer.builder()
				.chatClientBuilder(chatClient.mutate()).build();

		CompressionQueryTransformer compressionTransformer = CompressionQueryTransformer.builder()
				.chatClientBuilder(chatClient.mutate()).build();

		TranslationQueryTransformer translationTransformer = TranslationQueryTransformer.builder()
				.chatClientBuilder(chatClient.mutate()).targetLanguage("en").build();

		MultiQueryExpander expander = MultiQueryExpander.builder().chatClientBuilder(chatClient.mutate())
				.numberOfQueries(3).build();

		ContextualQueryAugmenter contextAugmenter = ContextualQueryAugmenter.builder().allowEmptyContext(true).build();

		return RetrievalAugmentationAdvisor.builder()
				.queryTransformers(hospitalTerminologyTransformer, rewriteTransformer, compressionTransformer,
						translationTransformer)
				.queryExpander(expander).documentRetriever(retriever).queryAugmenter(contextAugmenter).build();
	}

	private QueryTransformer buildHospitalTerminologyTransformer() {
		return query -> {
			String text = HOSPITAL_TERMINOLOGY_MAP.entrySet().stream()
					.reduce(query.text(),
						(str, entry) -> str.replaceAll("(?i)\\b" + entry.getKey() + "\\b", entry.getValue()),
						(s1, s2) -> s1);
			return Query.builder().text(text).build();
		};
	}

	private String buildCitationString(List<Document> docs) {
		return docs.stream().map(doc -> {
			String source = (String) doc.getMetadata().getOrDefault("source", "unknown");
			String page = doc.getMetadata().getOrDefault("page", "N/A").toString();
			String keywords = (String) doc.getMetadata().getOrDefault("excerpt_keywords", "");
			String citation = "- " + source + " (Page: " + page + ")";
			if (!keywords.isBlank()) {
				citation += " [Keywords: " + keywords + "]";
			}
			return citation;
		}).distinct().collect(Collectors.joining("\n"));
	}

	private AuditLog buildAuditLog(String chatId, String userQuery, Map<String, String> filters,
			List<Document> retrievedDocs, String response) {
		AuditLog audit = new AuditLog();
		audit.workflowId = chatId;
		audit.timestamp = Instant.now();
		audit.userQuery = userQuery;
		audit.rewrittenQuery = userQuery;
		audit.appliedFilters = filters != null ? filters : Map.of();
		audit.retrievedDocuments = retrievedDocs.stream()
				.map(doc -> new AuditLog.RetrievedDocument((String) doc.getMetadata().getOrDefault("source", "unknown"),
						doc.getMetadata().getOrDefault("page", "N/A").toString(),
						doc.getMetadata().getOrDefault("section_summary", "").toString()))
				.collect(Collectors.toList());
		audit.citations = retrievedDocs.stream().map(doc -> doc.getMetadata().getOrDefault("source", "unknown")
				+ " (Page: " + doc.getMetadata().getOrDefault("page", "N/A") + ")").distinct()
				.collect(Collectors.toList());
		audit.response = response;
		return audit;
	}
}

package com.example.hospital_assistant.model;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public class AuditLog {
    public String workflowId;
    public Instant timestamp;
    public String userQuery;
    public String rewrittenQuery;
    public Map<String, String> appliedFilters;
    public List<RetrievedDocument> retrievedDocuments;
    public String response;
    public List<String> citations;

    public AuditLog() {
    }

    public static class RetrievedDocument {
        public String source;
        public String page;
        public String excerpt;

        public RetrievedDocument() {
        }

        public RetrievedDocument(String source, String page, String excerpt) {
            this.source = source;
            this.page = page;
            this.excerpt = excerpt;
        }
    }
}
export interface RetrievedDocument {
  source: string;
  page: string;
  excerpt: string;
}

export interface AuditLog {
  workflowId: string;
  timestamp: string;
  userQuery: string;
  rewrittenQuery: string;
  appliedFilters: { [key: string]: string };
  retrievedDocuments: RetrievedDocument[];
  response: string;
  citations: string[];
}

export interface ChatResponse {
  answer: string;
  sources: string;
}

export interface ChatMessage {
  role: 'user' | 'assistant';
  content: string;
  sources?: string;
  timestamp: Date;
}

export interface ChatHistoryEntry {
  chatId?: string;
  role: 'user' | 'assistant';
  content: string;
  timestamp: string;
}

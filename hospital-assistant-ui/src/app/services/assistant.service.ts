import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { AuditLog, ChatHistoryEntry, ChatResponse } from '../models/audit-log.model';

@Injectable({ providedIn: 'root' })
export class AssistantService {

  private baseUrl = 'http://localhost:8080/ai';

  constructor(private http: HttpClient) {}

  ingestDocuments(): Observable<string> {
    return this.http.post(this.baseUrl + '/ingest', null, { responseType: 'text' });
  }

  chatSync(message: string, sessionId: string, filters?: { [key: string]: string }): Observable<ChatResponse> {
    return this.http.post<ChatResponse>(this.baseUrl + '/chat/sync', {
      message,
      sessionId,
      filters: filters || {}
    });
  }

  chatAsync(message: string, sessionId: string, filters?: { [key: string]: string }): Observable<string> {
    return new Observable(observer => {
      const abortController = new AbortController();
      const body = JSON.stringify({
        message,
        sessionId,
        filters: filters || {}
      });

      fetch(this.baseUrl + '/chat/async', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body,
        signal: abortController.signal
      }).then(response => {
        if (!response.ok) {
          observer.error('Request failed: ' + response.statusText);
          return;
        }
        const reader = response.body?.getReader();
        const decoder = new TextDecoder();
        if (!reader) {
          observer.error('No response body');
          return;
        }

        const read = (): void => {
          reader.read().then(({ done, value }) => {
            if (done) {
              observer.complete();
              return;
            }
            const text = decoder.decode(value, { stream: true });
            // Parse SSE data lines
            const lines = text.split('\n');
            for (const line of lines) {
              if (line.startsWith('data:')) {
                observer.next(line.substring(5));
              } else if (line.trim().length > 0) {
                observer.next(line);
              }
            }
            read();
          }).catch(err => observer.error(err));
        };
        read();

      }).catch(err => {
        if (err?.name === 'AbortError') {
          observer.complete();
          return;
        }
        observer.error(err);
      });

      return () => abortController.abort();
    });
  }

  getAudit(workflowId: string): Observable<AuditLog[]> {
    return this.http.get<AuditLog[]>(this.baseUrl + '/audit/' + encodeURIComponent(workflowId));
  }

  getHistory(chatId: string): Observable<ChatHistoryEntry[]> {
    return this.http.get<ChatHistoryEntry[]>(this.baseUrl + '/history/' + encodeURIComponent(chatId));
  }

  getAllHistory(): Observable<ChatHistoryEntry[]> {
    return this.http.get<ChatHistoryEntry[]>(this.baseUrl + '/history');
  }
}

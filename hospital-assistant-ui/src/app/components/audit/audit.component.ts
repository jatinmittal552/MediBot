import { Component, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AssistantService } from '../../services/assistant.service';
import { AuditLog, ChatHistoryEntry } from '../../models/audit-log.model';

@Component({
  selector: 'app-audit',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './audit.component.html',
  styleUrls: ['./audit.component.css']
})
export class AuditComponent implements OnInit {
  workflowId = '';
  auditLogs: AuditLog[] = [];
  selectedLog: AuditLog | null = null;
  loading = false;
  error = '';
  
  // Session-based audit discovery
  allSessions: { chatId: string; preview: string; latestTime: Date }[] = [];
  sessionLoading = false;
  showSessionList = false;

  constructor(private assistantService: AssistantService) {}

  ngOnInit(): void {
    this.loadAllSessions();
  }

  /**
   * Load all unique chat sessions to help users discover audit trails
   */
  loadAllSessions(): void {
    this.sessionLoading = true;
    this.assistantService.getAllHistory().subscribe({
      next: (entries: ChatHistoryEntry[]) => {
        const sessionMap = new Map<string, ChatHistoryEntry[]>();
        for (const entry of entries) {
          const chatId = entry.chatId || 'unknown';
          if (!sessionMap.has(chatId)) {
            sessionMap.set(chatId, []);
          }
          sessionMap.get(chatId)!.push(entry);
        }

        this.allSessions = Array.from(sessionMap.entries()).map(([chatId, msgs]) => {
          const userMsg = msgs.find(m => m.role === 'user')?.content || 'No preview';
          const latestTime = new Date(msgs[msgs.length - 1].timestamp);
          return {
            chatId,
            preview: userMsg.length > 50 ? userMsg.substring(0, 50) + '...' : userMsg,
            latestTime
          };
        }).sort((a, b) => b.latestTime.getTime() - a.latestTime.getTime());
        this.sessionLoading = false;
      },
      error: err => {
        this.sessionLoading = false;
        console.error('Error loading sessions:', err);
      }
    });
  }

  /**
   * Quick-select a session to view its full audit trail
   */
  selectSession(chatId: string): void {
    this.workflowId = chatId;
    this.showSessionList = false;
    this.fetchAudit();
  }

  fetchAudit(): void {
    const id = this.workflowId.trim();
    if (!id) return;

    this.loading = true;
    this.error = '';
    this.auditLogs = [];
    this.selectedLog = null;

    this.assistantService.getAudit(id).subscribe({
      next: logs => {
        this.auditLogs = logs;
        this.loading = false;
        if (logs.length === 0) {
          this.error = 'No audit logs found for this session ID.';
        }
      },
      error: err => {
        this.loading = false;
        if (err.status === 404) {
          this.error = 'No audit logs found for session ID: ' + id;
        } else {
          this.error = 'Error fetching audit: ' + (err.error || err.message);
        }
      }
    });
  }

  selectLog(log: AuditLog): void {
    this.selectedLog = this.selectedLog === log ? null : log;
  }

  onKeyDown(event: KeyboardEvent): void {
    if (event.key === 'Enter') {
      this.fetchAudit();
    }
  }

  toggleSessionList(): void {
    this.showSessionList = !this.showSessionList;
  }
}

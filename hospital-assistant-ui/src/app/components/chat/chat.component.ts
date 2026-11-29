import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Subscription } from 'rxjs';
import { AssistantService } from '../../services/assistant.service';
import { ChatHistoryEntry, ChatMessage } from '../../models/audit-log.model';

@Component({
  selector: 'app-chat',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './chat.component.html',
  styleUrls: ['./chat.component.css']
})
export class ChatComponent {
  private static readonly SOURCE_MARKERS = ['---Sources:', '\n\n---\nSources:\n'];
  private activeChatRequest: Subscription | null = null;
  private activeHistoryRequest: Subscription | null = null;

  userInput = '';
  sessionId = '';
  messages: ChatMessage[] = [];
  loading = false;
  useStreaming = false;
  ingestStatus = '';
  activeTab: 'chat' | 'history' = 'chat';
  allHistoryData: ChatHistoryEntry[] = [];
  groupedHistory: { [chatId: string]: ChatHistoryEntry[] } = {};
  selectedChatId: string | null = null;
  selectedChatMessages: ChatMessage[] = [];
  historyInput = '';
  historyLoading = false;
  Object = Object;

  constructor(private assistantService: AssistantService, private router: Router) {
    this.sessionId = 'session-' + Math.random().toString(36).substring(2, 9);
  }

  sendMessage(): void {
    const text = this.userInput.trim();
    if (!text || this.loading) return;

    this.messages.push({ role: 'user', content: text, timestamp: new Date() });
    this.userInput = '';
    this.loading = true;

    if (this.useStreaming) {
      this.sendStreaming(text);
    } else {
      this.sendSync(text);
    }
  }

  private sendSync(text: string): void {
    this.activeChatRequest = this.assistantService.chatSync(text, this.sessionId)
      .subscribe({
        next: (res: any) => {
          console.log('[chatSync response]', res);
          this.loading = false;
          this.activeChatRequest = null;
          let answer = res?.answer ?? res?.response ?? 'No answer received';
          let sources = (res?.sources ?? res?.citations ?? '').toString().trim();

          const parsed = this.splitAnswerAndSources(answer);
          answer = parsed.answer;
          if (!sources && parsed.sources) {
            sources = parsed.sources;
          }

          this.messages.push({
            role: 'assistant',
            content: answer,
            sources: sources || undefined,
            timestamp: new Date()
          });
        },
        error: err => {
          this.loading = false;
          this.activeChatRequest = null;
          const msg = err?.error?.message || err?.error || err?.message || err?.statusText || 'Something went wrong';
          this.messages.push({
            role: 'assistant',
            content: 'Error: ' + msg,
            timestamp: new Date()
          });
        }
      });
  }

  private sendStreaming(text: string): void {
    const assistantMsg: ChatMessage = { role: 'assistant', content: '', timestamp: new Date() };
    let rawResponse = '';
    this.messages.push(assistantMsg);

    this.activeChatRequest = this.assistantService.chatAsync(text, this.sessionId).subscribe({
      next: token => {
        rawResponse += token;
        const { answer, sources } = this.splitAnswerAndSources(rawResponse);
        assistantMsg.content = answer;
        assistantMsg.sources = sources || undefined;
      },
      error: err => {
        this.activeChatRequest = null;
        assistantMsg.content += '\n[Error: ' + (err.message || 'Stream failed') + ']';
        this.loading = false;
      },
      complete: () => {
        this.activeChatRequest = null;
        this.loading = false;
      }
    });
  }

  stopSearch(): void {
    if (!this.loading || !this.activeChatRequest) {
      return;
    }

    this.activeChatRequest.unsubscribe();
    this.activeChatRequest = null;
    this.loading = false;

    const latestAssistant = [...this.messages].reverse().find(m => m.role === 'assistant');
    if (latestAssistant) {
      const suffix = latestAssistant.content.trim().length > 0 ? '\n\n' : '';
      latestAssistant.content += suffix + '[Stopped by user]';
    }
  }

  openSources(sources?: string): void {
    if (!sources || !sources.trim()) {
      return;
    }
    this.router.navigate(['/sources'], { queryParams: { data: sources } });
  }

  private splitAnswerAndSources(rawResponse: string): { answer: string; sources: string } {
    // Try each marker in order
    for (const marker of ChatComponent.SOURCE_MARKERS) {
      const markerIndex = rawResponse.indexOf(marker);
      if (markerIndex >= 0) {
        const answer = rawResponse.slice(0, markerIndex).trimEnd();
        const sources = rawResponse.slice(markerIndex + marker.length).trim();
        return { answer, sources };
      }
    }
    return { answer: rawResponse, sources: '' };
  }

  ingestDocuments(): void {
    this.ingestStatus = 'Ingesting...';
    this.assistantService.ingestDocuments().subscribe({
      next: res => this.ingestStatus = res,
      error: err => this.ingestStatus = 'Error: ' + (err.error || err.message)
    });
  }

  newSession(): void {
    this.sessionId = 'session-' + Math.random().toString(36).substring(2, 9);
    this.messages = [];
  }

  loadHistory(): void {
    if (!this.sessionId.trim()) {
      return;
    }

    this.assistantService.getHistory(this.sessionId).subscribe({
      next: (entries: ChatHistoryEntry[]) => {
        this.messages = entries.map(entry => ({
          role: entry.role,
          content: entry.content,
          timestamp: new Date(entry.timestamp)
        }));
      },
      error: err => {
        this.messages.push({
          role: 'assistant',
          content: 'Error loading history: ' + (err?.error?.message || err?.error || err?.message || 'Something went wrong'),
          timestamp: new Date()
        });
      }
    });
  }

  onKeyDown(event: KeyboardEvent): void {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault();
      this.sendMessage();
    }
  }

  loadAllHistory(): void {
    this.assistantService.getAllHistory().subscribe({
      next: (entries: ChatHistoryEntry[]) => {
        this.allHistoryData = entries;
        this.groupHistoryByChatId();
        this.activeTab = 'history';
      },
      error: err => {
        console.error('Error loading all history:', err);
      }
    });
  }

  private groupHistoryByChatId(): void {
    this.groupedHistory = {};
    for (const entry of this.allHistoryData) {
      const chatId = entry.chatId || 'unknown';
      if (!this.groupedHistory[chatId]) {
        this.groupedHistory[chatId] = [];
      }
      this.groupedHistory[chatId].push(entry);
    }
  }

  selectChat(chatId: string): void {
    this.selectedChatId = chatId;
    const entries = this.groupedHistory[chatId] || [];
    this.selectedChatMessages = entries.map(entry => ({
      role: entry.role,
      content: entry.content,
      timestamp: new Date(entry.timestamp)
    }));
  }

  getChatPreview(chatId: string): string {
    const entries = this.groupedHistory[chatId] || [];
    const userMessage = entries.find(e => e.role === 'user')?.content || 'No preview';
    return userMessage.length > 50 ? userMessage.substring(0, 50) + '...' : userMessage;
  }

  getLatestSessionTime(chatId: string): Date {
    const entries = this.groupedHistory[chatId] || [];
    if (entries.length === 0) return new Date(0);
    return new Date(entries[entries.length - 1].timestamp);
  }

  get sortedSessions(): { key: string; value: any[] }[] {
    return Object.keys(this.groupedHistory)
      .map(key => ({ key, value: this.groupedHistory[key] }))
      .sort((a, b) => this.getLatestSessionTime(b.key).getTime() - this.getLatestSessionTime(a.key).getTime());
  }

  backToChat(): void {
    this.activeTab = 'chat';
  }

  sendHistoryMessage(): void {
    const text = this.historyInput.trim();
    if (!text || this.historyLoading || !this.selectedChatId) return;

    this.selectedChatMessages.push({ role: 'user', content: text, timestamp: new Date() });
    this.historyInput = '';
    this.historyLoading = true;

    if (this.useStreaming) {
      this.sendHistoryStreaming(text);
    } else {
      this.sendHistorySync(text);
    }
  }

  private sendHistorySync(text: string): void {
    this.activeHistoryRequest = this.assistantService.chatSync(text, this.selectedChatId!)
      .subscribe({
        next: (res: any) => {
          this.historyLoading = false;
          this.activeHistoryRequest = null;
          let answer = res?.answer ?? res?.response ?? 'No answer received';
          let sources = (res?.sources ?? res?.citations ?? '').toString().trim();
          const parsed = this.splitAnswerAndSources(answer);
          answer = parsed.answer;
          if (!sources && parsed.sources) sources = parsed.sources;
          this.selectedChatMessages.push({
            role: 'assistant',
            content: answer,
            sources: sources || undefined,
            timestamp: new Date()
          });
          this.syncGroupedHistory();
        },
        error: err => {
          this.historyLoading = false;
          this.activeHistoryRequest = null;
          const msg = err?.error?.message || err?.error || err?.message || err?.statusText || 'Something went wrong';
          this.selectedChatMessages.push({
            role: 'assistant',
            content: 'Error: ' + msg,
            timestamp: new Date()
          });
        }
      });
  }

  private sendHistoryStreaming(text: string): void {
    const assistantMsg: ChatMessage = { role: 'assistant', content: '', timestamp: new Date() };
    let rawResponse = '';
    this.selectedChatMessages.push(assistantMsg);

    this.activeHistoryRequest = this.assistantService.chatAsync(text, this.selectedChatId!).subscribe({
      next: token => {
        rawResponse += token;
        const { answer, sources } = this.splitAnswerAndSources(rawResponse);
        assistantMsg.content = answer;
        assistantMsg.sources = sources || undefined;
      },
      error: err => {
        this.activeHistoryRequest = null;
        assistantMsg.content += '\n[Error: ' + (err.message || 'Stream failed') + ']';
        this.historyLoading = false;
      },
      complete: () => {
        this.activeHistoryRequest = null;
        this.historyLoading = false;
        this.syncGroupedHistory();
      }
    });
  }

  stopHistorySearch(): void {
    if (!this.historyLoading || !this.activeHistoryRequest) {
      return;
    }

    this.activeHistoryRequest.unsubscribe();
    this.activeHistoryRequest = null;
    this.historyLoading = false;

    const latestAssistant = [...this.selectedChatMessages].reverse().find(m => m.role === 'assistant');
    if (latestAssistant) {
      const suffix = latestAssistant.content.trim().length > 0 ? '\n\n' : '';
      latestAssistant.content += suffix + '[Stopped by user]';
    }
    this.syncGroupedHistory();
  }

  private syncGroupedHistory(): void {
    if (!this.selectedChatId) return;
    this.groupedHistory[this.selectedChatId] = this.selectedChatMessages.map(m => ({
      chatId: this.selectedChatId!,
      role: m.role,
      content: m.content,
      timestamp: m.timestamp.toISOString()
    }));
  }

  onHistoryKeyDown(event: KeyboardEvent): void {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault();
      this.sendHistoryMessage();
    }
  }
}

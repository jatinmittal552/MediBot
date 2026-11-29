import { Routes } from '@angular/router';
import { ChatComponent } from './components/chat/chat.component';
import { AuditComponent } from './components/audit/audit.component';
import { SourcesComponent } from './components/sources/sources.component';

export const routes: Routes = [
  { path: '', redirectTo: 'chat', pathMatch: 'full' },
  { path: 'chat', component: ChatComponent },
  { path: 'audit', component: AuditComponent },
  { path: 'sources', component: SourcesComponent }
];

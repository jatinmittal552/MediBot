import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, RouterLink } from '@angular/router';

@Component({
  selector: 'app-sources',
  standalone: true,
  imports: [CommonModule, RouterLink],
  templateUrl: './sources.component.html',
  styleUrls: ['./sources.component.css']
})
export class SourcesComponent {
  sourceText = '';

  constructor(private route: ActivatedRoute) {
    this.route.queryParamMap.subscribe(params => {
      this.sourceText = (params.get('data') || '').trim();
    });
  }
}

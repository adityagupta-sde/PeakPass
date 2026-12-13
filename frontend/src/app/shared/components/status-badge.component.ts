import { Component, input } from '@angular/core';

@Component({
  selector: 'app-status-badge',
  standalone: true,
  template: `<span class="badge" [attr.data-tone]="tone()">{{ displayLabel() }}</span>`,
  styles: [`
    .badge {
      display: inline-flex;
      align-items: center;
      padding: 0.22rem 0.6rem;
      font-family: var(--font-mono);
      font-size: 0.69rem;
      font-weight: 500;
      letter-spacing: 0.06em;
      text-transform: uppercase;
      border: 1px solid var(--border-strong);
      border-radius: 6px;
      background: rgba(255, 255, 255, 0.05);
      color: var(--text-secondary);
      white-space: nowrap;
    }
    .badge[data-tone="success"] {
      border-color: rgba(52, 211, 153, 0.35);
      color: #6ee7b7;
      background: rgba(52, 211, 153, 0.12);
    }
    .badge[data-tone="accent"] {
      border-color: rgba(139, 92, 246, 0.45);
      color: #c4b5fd;
      background: rgba(124, 58, 237, 0.16);
    }
    .badge[data-tone="warning"] {
      border-color: rgba(251, 191, 36, 0.42);
      color: #fcd34d;
      background: rgba(251, 191, 36, 0.12);
    }
    .badge[data-tone="danger"] {
      border-color: rgba(248, 113, 113, 0.4);
      color: #fca5a5;
      background: rgba(248, 113, 113, 0.12);
    }
  `]
})
export class StatusBadgeComponent {
  readonly status = input.required<string>();

  displayLabel(): string {
    const s = this.status().toUpperCase();
    if (s === 'ACTIVE') return 'PUBLISHED';
    if (s === 'PENDING_APPROVAL') return 'PENDING APPROVAL';
    return s.replace(/_/g, ' ');
  }

  tone(): 'success' | 'accent' | 'warning' | 'danger' | 'neutral' {
    const s = this.status().toUpperCase();
    if (s === 'CONFIRMED' || s === 'CAPTURED' || s === 'ACTIVE' || s === 'APPROVED') return 'success';
    if (s === 'PENDING' || s === 'PENDING_APPROVAL' || s === 'AUTHORIZED') return 'warning';
    if (s === 'HELD' || s === 'CREATED' || s === 'REFUNDED' || s === 'HOST') return 'accent';
    if (s === 'CANCELLED' || s === 'EXPIRED' || s === 'FAILED' || s === 'REJECTED' || s === 'REFUND_REQUIRED' || s === 'SUSPENDED') {
      return 'danger';
    }
    return 'neutral';
  }
}

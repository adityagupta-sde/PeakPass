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
      border: 1px solid var(--neutral-border);
      border-radius: 4px;
      background: var(--neutral-bg);
      color: var(--text-secondary);
      white-space: nowrap;
    }
    .badge[data-tone="success"] {
      border-color: var(--ok-border);
      color: var(--ok-text);
      background: var(--ok-bg);
    }
    .badge[data-tone="accent"] {
      border-color: var(--accent-soft-border);
      color: var(--accent);
      background: var(--accent-soft-bg);
    }
    .badge[data-tone="warning"] {
      border-color: var(--warn-border);
      color: var(--warn-text);
      background: var(--warn-bg);
    }
    .badge[data-tone="danger"] {
      border-color: var(--err-border);
      color: var(--err-text);
      background: var(--err-bg);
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

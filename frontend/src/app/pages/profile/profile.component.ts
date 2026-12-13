import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { HostService } from '../../core/services/host.service';
import { HostApplicationResponse } from '../../core/models/peakpass.models';
import { StatusBadgeComponent } from '../../shared/components/status-badge.component';
import { extractErrorMessage } from '../../core/utils/error.util';

@Component({
  selector: 'app-profile',
  standalone: true,
  imports: [RouterLink, DatePipe, StatusBadgeComponent],
  template: `
    <section class="page-shell">
      <div class="container narrow">
        <span class="eyebrow">Account</span>
        <h1>My Profile</h1>

        @if (feedback()) {
          <div class="alert alert-success">{{ feedback() }}</div>
        }
        @if (error()) {
          <div class="alert alert-error">{{ error() }}</div>
        }

        @if (auth.currentUser(); as user) {
          <div class="card panel">
            <div class="head-row">
              <div>
                <h2 style="margin: 0;">{{ user.fullName }}</h2>
                <p class="muted" style="margin: 0.2rem 0 0;">
                  {{ user.email }}
                  <span class="verify-pill" [class.verified]="user.emailVerified">
                    {{ user.emailVerified ? 'Verified' : 'Unverified' }}
                  </span>
                </p>
              </div>
              <div class="badge-group">
                <app-status-badge [status]="user.role" />
                <app-status-badge [status]="user.active ? 'ACTIVE' : 'SUSPENDED'" />
              </div>
            </div>

            <div class="ledger">
              <div class="row">
                <span>Phone</span>
                <span>
                  {{ user.phone || 'Not provided' }}
                  @if (user.phone) {
                    <span class="verify-pill" [class.verified]="user.phoneVerified">
                      {{ user.phoneVerified ? 'Verified' : 'Unverified' }}
                    </span>
                  }
                </span>
              </div>
              <div class="row">
                <span>Member Since</span>
                <span class="mono">{{ user.createdAt | date: 'mediumDate' }}</span>
              </div>
            </div>

            <div class="actions">
              <a routerLink="/my-bookings" class="btn btn-primary">My Bookings</a>
              @if (auth.isHost()) {
                <a routerLink="/host/dashboard" class="btn">Host Dashboard</a>
              } @else if (auth.isAdmin()) {
                <a routerLink="/admin" class="btn">Admin Console</a>
              } @else {
                <a routerLink="/host/apply" class="btn">Host an Event</a>
              }
              <button type="button" class="btn" [disabled]="syncing()" (click)="syncRole()">
                {{ syncing() ? 'Refreshing…' : 'Refresh Account' }}
              </button>
            </div>
          </div>

          @if (applications().length > 0) {
            <div class="card panel" style="margin-top: 1.5rem;">
              <h3 style="margin-top: 0;">Host Organizer Profile</h3>
              @for (app of applications(); track app.id) {
                <div class="app-row">
                  <div>
                    <strong>{{ app.organizationName }}</strong>
                    <div class="muted" style="font-size: 0.84rem;">
                      {{ app.organizerName }} · {{ app.contactEmail }} · {{ app.contactPhone }}
                    </div>
                  </div>
                  <app-status-badge [status]="app.status" />
                </div>
              }
            </div>
          }
        }
      </div>
    </section>
  `,
  styles: [`
    .narrow { max-width: 780px; }
    h1 { margin: 0.25rem 0 1.25rem; }
    .panel { padding: 1.75rem; }
    .head-row {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 1rem;
      flex-wrap: wrap;
      margin-bottom: 1.25rem;
    }
    .badge-group { display: flex; gap: 0.5rem; }
    .verify-pill {
      display: inline-block;
      margin-left: 0.45rem;
      padding: 0.12rem 0.45rem;
      border-radius: 4px;
      font-family: var(--font-mono);
      font-size: 0.68rem;
      background: rgba(251, 191, 36, 0.12);
      border: 1px solid rgba(251, 191, 36, 0.38);
      color: #fcd34d;
    }
    .verify-pill.verified {
      background: rgba(52, 211, 153, 0.12);
      border-color: rgba(52, 211, 153, 0.35);
      color: #6ee7b7;
    }
    .ledger { margin: 1rem 0 1.4rem; }
    .row {
      display: flex;
      justify-content: space-between;
      padding: 0.65rem 0;
      border-bottom: 1px dashed var(--border);
      font-size: 0.92rem;
    }
    .row span:first-child { color: var(--text-secondary); }
    .actions { display: flex; gap: 0.75rem; flex-wrap: wrap; }
    .app-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding: 0.75rem 0;
      border-bottom: 1px dashed var(--border);
      gap: 1rem;
    }
  `]
})
export class ProfileComponent implements OnInit {
  readonly auth = inject(AuthService);
  private readonly hostService = inject(HostService);

  readonly applications = signal<HostApplicationResponse[]>([]);
  readonly syncing = signal(false);
  readonly feedback = signal<string | null>(null);
  readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.hostService.getMyApplications().subscribe({
      next: (list) => this.applications.set(list),
      error: () => {
        // Ignore if unapplicable
      }
    });
  }

  syncRole(): void {
    this.syncing.set(true);
    this.feedback.set(null);
    this.error.set(null);
    this.auth.refreshSession().subscribe({
      next: (res) => {
        this.syncing.set(false);
        this.feedback.set(`Account synced. Current role: ${res.user.role}.`);
      },
      error: (err) => {
        this.syncing.set(false);
        this.error.set(extractErrorMessage(err));
      }
    });
  }
}

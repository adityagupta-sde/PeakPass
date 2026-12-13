import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { HostService } from '../../core/services/host.service';
import { MediaUploadService } from '../../core/services/media-upload.service';
import { HostApplicationResponse } from '../../core/models/peakpass.models';
import { resolveMediaUrl } from '../../core/data/event-catalog.util';
import { EmailOtpVerificationComponent } from '../../shared/components/email-otp-verification.component';
import { StatusBadgeComponent } from '../../shared/components/status-badge.component';
import { extractErrorMessage } from '../../core/utils/error.util';

@Component({
  selector: 'app-host-application',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink, DatePipe, StatusBadgeComponent, EmailOtpVerificationComponent],
  template: `
    <section class="page-shell">
      <div class="container narrow">
        <span class="eyebrow">Host Registration</span>
        <h1>Host an Event on PeakPass</h1>
        <p class="muted intro">
          Submit your organizer details using your existing verified PeakPass account. Once an administrator approves your request, Host Dashboard access unlocks automatically without creating a second account.
        </p>

        @if (!auth.isAuthenticated()) {
          <div class="card panel">
            <h2>Sign in to start hosting</h2>
            <p class="muted">
              Sign in with your User Login or create one account to book tickets and host events.
            </p>
            <div class="btn-row">
              <a routerLink="/login" [queryParams]="{ redirect: '/host/apply' }" class="btn btn-primary">User Login</a>
              <a routerLink="/register" [queryParams]="{ redirect: '/host/apply' }" class="btn">Create Account</a>
            </div>
          </div>
        } @else if (auth.isAdmin()) {
          <div class="card panel">
            <h2>Administrator Account</h2>
            <p class="muted">The platform administrator manages catalog operations from the Admin Console.</p>
            <a routerLink="/admin" class="btn btn-primary">Open Admin Console</a>
          </div>
        } @else if (auth.currentUser(); as user) {
          @if (!user.emailVerified) {
            <app-email-otp-verification [email]="user.email" (verified)="onEmailVerified()" />
          } @else if (auth.isHost()) {
            <div class="card panel">
              <div class="status-head">
                <h2>Host Access Active</h2>
                <app-status-badge status="HOST" />
              </div>
              <p class="muted">
                Your email (<strong>{{ user.email }}</strong>) is verified and Host Dashboard access is active alongside your personal ticket bookings.
              </p>
              <a routerLink="/host/dashboard" class="btn btn-primary">Open Host Dashboard</a>
            </div>
          } @else if (pendingApplication(); as pending) {
            @if (verifiedBanner()) {
              <div class="alert alert-success">{{ verifiedBanner() }}</div>
            }
            <div class="card panel">
              <div class="status-head">
                <h2>Host Request Pending Approval</h2>
                <app-status-badge [status]="pending.status" />
              </div>
              <p class="muted">
                Your organizer request for <strong>{{ pending.organizationName }}</strong> has been submitted and is awaiting PeakPass administrator review.
              </p>
              <div class="summary-meta muted">
                <div>Organizer: <strong>{{ pending.organizerName }}</strong></div>
                <div>Contact: {{ pending.contactEmail }} · {{ pending.contactPhone }}</div>
                <div>Submitted: {{ pending.createdAt | date: 'medium' }}</div>
              </div>
              <div class="btn-row">
                <button type="button" class="btn btn-primary" (click)="checkApprovalStatus()">Check Approval Status</button>
                <a routerLink="/events" class="btn">Explore Events</a>
              </div>
            </div>
          } @else {
            @if (verifiedBanner()) {
              <div class="alert alert-success">{{ verifiedBanner() }}</div>
            }
            @if (latestRejectedApplication(); as rejected) {
              <div class="alert alert-error">
                Previous host request for <strong>{{ rejected.organizationName }}</strong> was rejected
                @if (rejected.rejectionReason) {
                  : {{ rejected.rejectionReason }}
                }
                You can update your organizer details below and submit a new request.
              </div>
            }
            @if (error()) {
              <div class="alert alert-error">{{ error() }}</div>
            }

            <div class="card panel">
              <h2>Organizer Details</h2>
              <p class="muted" style="margin-bottom: 1.2rem;">
                Account: <strong>{{ user.email }}</strong>
                <span class="verify-pill verified">Email Verified</span>
                @if (user.phone) {
                  <span class="verify-pill" [class.verified]="user.phoneVerified">
                    {{ user.phoneVerified ? 'Phone Verified' : 'Phone Unverified' }}
                  </span>
                }
              </p>

              <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
                <div class="two-col">
                  <div class="field">
                    <label for="orgName">Organizer Full Name</label>
                    <input id="orgName" type="text" formControlName="organizerName" placeholder="Your full name" />
                  </div>
                  <div class="field">
                    <label for="orgBrand">Organization / Collective Name</label>
                    <input id="orgBrand" type="text" formControlName="organizationName" placeholder="e.g. Skyline Live Events" />
                  </div>
                </div>

                <div class="two-col">
                  <div class="field">
                    <label for="cEmail">Contact Email</label>
                    <input id="cEmail" type="email" formControlName="contactEmail" />
                  </div>
                  <div class="field">
                    <label for="cPhone">Contact Phone Number (required)</label>
                    <input id="cPhone" type="tel" formControlName="contactPhone" placeholder="+91 9876543210" />
                    @if (form.controls.contactPhone.invalid && form.controls.contactPhone.touched) {
                      <span class="field-error">Enter a valid 10-15 digit phone number.</span>
                    }
                  </div>
                </div>

                <div class="field">
                  <label for="web">Website or Social Profile (optional)</label>
                  <input id="web" type="text" formControlName="websiteOrSocial" placeholder="https://instagram.com/yourorg" />
                </div>

                <div class="field">
                  <label for="hostLogoFile">Organizer / Brand Image (from Device or Gallery, optional)</label>
                  <div class="upload-box">
                    <input
                      id="hostLogoFile"
                      type="file"
                      accept="image/*"
                      [disabled]="uploadingLogo()"
                      (change)="onLogoSelected($event)" />
                    <span class="muted upload-hint">
                      {{ uploadingLogo() ? 'Uploading image…' : 'JPG, PNG, WebP or GIF up to 5 MB' }}
                    </span>
                  </div>
                  @if (logoError()) {
                    <span class="field-error">{{ logoError() }}</span>
                  }
                  @if (form.controls.logoUrl.value) {
                    <div class="upload-preview">
                      <img [src]="previewUrl(form.controls.logoUrl.value)" alt="Organizer image preview" />
                      <button type="button" class="btn btn-sm btn-danger" (click)="clearLogo()">Remove Image</button>
                    </div>
                  }
                </div>

                <div class="field">
                  <label for="bio">About Your Events (optional)</label>
                  <textarea
                    id="bio"
                    rows="3"
                    formControlName="bio"
                    placeholder="Describe the events you plan to host on PeakPass."></textarea>
                </div>

                <button type="submit" class="btn btn-primary" [disabled]="form.invalid || submitting() || uploadingLogo()">
                  {{ submitting() ? 'Submitting Request…' : 'Submit Host Request' }}
                </button>
              </form>
            </div>
          }
        }
      </div>
    </section>
  `,
  styles: [`
    .narrow { max-width: 820px; }
    .intro { margin: 0.45rem 0 1.75rem; max-width: 66ch; }
    .panel { padding: 1.75rem; }
    .status-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 1rem;
      flex-wrap: wrap;
      margin-bottom: 0.75rem;
    }
    .verify-pill {
      display: inline-block;
      margin-left: 0.5rem;
      padding: 0.14rem 0.5rem;
      border-radius: 4px;
      font-family: var(--font-mono);
      font-size: 0.7rem;
      background: rgba(251, 191, 36, 0.12);
      border: 1px solid rgba(251, 191, 36, 0.38);
      color: #fcd34d;
    }
    .verify-pill.verified {
      background: rgba(52, 211, 153, 0.12);
      border-color: rgba(52, 211, 153, 0.35);
      color: #6ee7b7;
    }
    .two-col {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 1rem;
    }
    .upload-box {
      display: flex;
      flex-direction: column;
      gap: 0.45rem;
      padding: 0.85rem 1rem;
      background: var(--bg-elevated);
      border: 1px dashed var(--border-strong);
      border-radius: 8px;
    }
    .upload-box input[type="file"] {
      border: none;
      padding: 0;
      background: transparent;
      color: var(--text-secondary);
      font-size: 0.86rem;
    }
    .upload-hint { font-size: 0.78rem; }
    .upload-preview {
      display: flex;
      align-items: center;
      gap: 1rem;
      margin-top: 0.65rem;
    }
    .upload-preview img {
      width: 72px;
      height: 72px;
      object-fit: cover;
      border-radius: 8px;
      border: 1px solid var(--border-strong);
    }
    .btn-row {
      display: flex;
      gap: 0.75rem;
      flex-wrap: wrap;
      margin-top: 1.15rem;
    }
    .summary-meta {
      display: flex;
      flex-direction: column;
      gap: 0.3rem;
      font-size: 0.9rem;
      margin-top: 0.75rem;
    }
    @media (max-width: 680px) {
      .two-col { grid-template-columns: 1fr; }
    }
  `]
})
export class HostApplicationComponent implements OnInit {
  readonly auth = inject(AuthService);
  private readonly hostService = inject(HostService);
  private readonly mediaUpload = inject(MediaUploadService);
  private readonly fb = inject(FormBuilder);
  private readonly router = inject(Router);

  readonly submitting = signal(false);
  readonly uploadingLogo = signal(false);
  readonly error = signal<string | null>(null);
  readonly logoError = signal<string | null>(null);
  readonly verifiedBanner = signal<string | null>(null);
  readonly applications = signal<HostApplicationResponse[]>([]);
  readonly pendingApplication = computed(() =>
    this.applications().find((a) => a.status === 'PENDING') ?? null
  );
  readonly latestRejectedApplication = computed(() => {
    const first = this.applications()[0];
    return first && first.status === 'REJECTED' ? first : null;
  });

  readonly form = this.fb.nonNullable.group({
    organizerName: ['', [Validators.required, Validators.maxLength(150)]],
    organizationName: ['', [Validators.required, Validators.maxLength(200)]],
    contactEmail: ['', [Validators.required, Validators.email]],
    contactPhone: [
      '',
      [Validators.required, Validators.pattern(/^[+]?[0-9\s-]{10,15}$/), Validators.maxLength(20)]
    ],
    websiteOrSocial: ['', [Validators.maxLength(300)]],
    logoUrl: ['', [Validators.maxLength(500)]],
    bio: ['', [Validators.maxLength(2000)]]
  });

  ngOnInit(): void {
    const user = this.auth.currentUser();
    if (user) {
      this.patchUserDefaults(user.fullName, user.email, user.phone);
      this.auth.refreshMe().subscribe({
        next: (fresh) => this.patchUserDefaults(fresh.fullName, fresh.email, fresh.phone),
        error: () => {}
      });
      this.loadApplications();
    }
  }

  checkApprovalStatus(): void {
    this.auth.refreshMe().subscribe({
      next: () => this.loadApplications(),
      error: () => this.loadApplications()
    });
  }

  private loadApplications(): void {
    this.hostService.getMyApplications().subscribe({
      next: (list) => this.applications.set(list),
      error: () => {}
    });
  }

  onEmailVerified(): void {
    this.verifiedBanner.set('Email verified successfully. Complete your organizer profile to continue.');
    const user = this.auth.currentUser();
    if (user) {
      this.patchUserDefaults(user.fullName, user.email, user.phone);
    }
  }

  onLogoSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;

    this.logoError.set(null);
    this.uploadingLogo.set(true);
    this.mediaUpload.uploadImage(file).subscribe({
      next: (uploaded) => {
        this.uploadingLogo.set(false);
        this.form.patchValue({ logoUrl: uploaded.url });
      },
      error: (err) => {
        this.uploadingLogo.set(false);
        this.logoError.set(extractErrorMessage(err, 'Could not upload image.'));
        input.value = '';
      }
    });
  }

  clearLogo(): void {
    this.form.patchValue({ logoUrl: '' });
    this.logoError.set(null);
  }

  previewUrl(url: string): string {
    return resolveMediaUrl(url);
  }

  submit(): void {
    if (this.form.invalid || this.uploadingLogo()) {
      this.form.markAllAsTouched();
      return;
    }
    this.submitting.set(true);
    this.error.set(null);

    const v = this.form.getRawValue();
    this.hostService
      .submitApplication({
        organizerName: v.organizerName,
        organizationName: v.organizationName,
        contactEmail: v.contactEmail,
        contactPhone: v.contactPhone,
        websiteOrSocial: v.websiteOrSocial || undefined,
        logoUrl: v.logoUrl || undefined,
        bio: v.bio || undefined
      })
      .subscribe({
        next: (res) => {
          this.submitting.set(false);
          if (res.application.status === 'APPROVED' && this.auth.isHost()) {
            this.router.navigate(['/host/dashboard']);
            return;
          }
          this.verifiedBanner.set('Your host request has been submitted and is now pending administrator approval.');
          this.loadApplications();
        },
        error: (err) => {
          this.submitting.set(false);
          this.error.set(extractErrorMessage(err));
        }
      });
  }

  private patchUserDefaults(fullName: string, email: string, phone: string | null): void {
    this.form.patchValue({
      organizerName: this.form.controls.organizerName.value || fullName,
      contactEmail: this.form.controls.contactEmail.value || email,
      contactPhone: this.form.controls.contactPhone.value || phone || ''
    });
  }
}

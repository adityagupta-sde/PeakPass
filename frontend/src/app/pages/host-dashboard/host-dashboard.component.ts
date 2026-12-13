import { Component, OnInit, inject, signal } from '@angular/core';
import { CurrencyPipe, DatePipe } from '@angular/common';
import { FormArray, FormBuilder, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { HostService } from '../../core/services/host.service';
import { MediaUploadService } from '../../core/services/media-upload.service';
import {
  AdminBookingDetail,
  HostDashboardResponse,
  HostEventSummary
} from '../../core/models/peakpass.models';
import { StatusBadgeComponent } from '../../shared/components/status-badge.component';
import { EmailOtpVerificationComponent } from '../../shared/components/email-otp-verification.component';
import { TicketVerifierComponent } from '../../shared/components/ticket-verifier.component';
import { PEAKPASS_CATEGORIES, resolveMediaUrl } from '../../core/data/event-catalog.util';
import { extractErrorMessage } from '../../core/utils/error.util';

@Component({
  selector: 'app-host-dashboard',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    FormsModule,
    RouterLink,
    CurrencyPipe,
    DatePipe,
    StatusBadgeComponent,
    EmailOtpVerificationComponent,
    TicketVerifierComponent
  ],
  template: `
    <section class="page-shell">
      <div class="container">
        <div class="page-head">
          <div>
            <span class="eyebrow">Organizer Workspace</span>
            <h1>Host Dashboard</h1>
          </div>
          <button
            type="button"
            class="btn btn-primary"
            [disabled]="!canCreateEvents()"
            (click)="openCreateForm()">
            + Create New Event
          </button>
        </div>

        @if (!canCreateEvents()) {
          <div style="margin-bottom: 1.5rem;">
            <app-email-otp-verification
              [email]="auth.currentUser()?.email ?? ''"
              (verified)="onEmailVerified()" />
          </div>
        }

        @if (feedback()) {
          <div class="alert alert-success">{{ feedback() }}</div>
        }
        @if (error()) {
          <div class="alert alert-error">{{ error() }}</div>
        }

        @if (dashboard(); as dash) {
          <div class="kpi-grid">
            <div class="card kpi-card">
              <span class="kpi-label">Total Events</span>
              <strong class="kpi-val mono">{{ dash.totalEvents }}</strong>
              <span class="kpi-sub">{{ dash.publishedEvents }} published · {{ dash.pendingEvents }} pending</span>
            </div>
            <div class="card kpi-card">
              <span class="kpi-label">Tickets Sold</span>
              <strong class="kpi-val mono">{{ dash.totalTicketsSold }}</strong>
              <span class="kpi-sub">Across confirmed bookings</span>
            </div>
            <div class="card kpi-card">
              <span class="kpi-label">Confirmed Bookings</span>
              <strong class="kpi-val mono">{{ dash.totalConfirmedBookings }}</strong>
              <span class="kpi-sub">Verified customer orders</span>
            </div>
            <div class="card kpi-card">
              <span class="kpi-label">Total Ticket Sales Revenue</span>
              <strong class="kpi-val mono">{{ dash.totalRevenue | currency: 'INR' : 'symbol' : '1.2-2' }}</strong>
              <span class="kpi-sub">100% eligible confirmed sales</span>
            </div>
          </div>
        }

        <div class="tabs">
          <button type="button" class="tab-btn" [class.active]="tab() === 'events'" (click)="tab.set('events')">
            My Events ({{ dashboard()?.events?.length ?? 0 }})
          </button>
          <button type="button" class="tab-btn" [class.active]="tab() === 'form'" (click)="tab.set('form')">
            {{ editingEventId() ? 'Edit Event #' + editingEventId() : 'Create Event' }}
          </button>
          <button type="button" class="tab-btn" [class.active]="tab() === 'bookings'" (click)="loadBookings()">
            Customer Bookings ({{ bookings().length }})
          </button>
        </div>

        @if (tab() === 'events') {
          @if (loading()) {
            <div class="card empty-box">Loading host events…</div>
          } @else if (!dashboard() || dashboard()!.events.length === 0) {
            <div class="card empty-box">
              <h3>No events created yet</h3>
              <p class="muted">Create your first event, add ticket tiers and capacity, and submit it for administrator approval.</p>
              <button type="button" class="btn btn-primary" (click)="openCreateForm()">Create First Event</button>
            </div>
          } @else {
            <div class="event-stack">
              @for (ev of dashboard()!.events; track ev.id) {
                <article class="card host-event-card">
                  <div class="ev-top">
                    <div style="display:flex;gap:1rem;align-items:flex-start;">
                      @if (ev.bannerUrl) {
                        <img class="ev-thumb" [src]="previewImageUrl(ev.bannerUrl)" [alt]="ev.name" />
                      }
                      <div>
                        <div class="meta-line">
                          <span class="eyebrow">{{ ev.category || 'Event' }}</span>
                          <app-status-badge [status]="ev.status" />
                        </div>
                        <h2>{{ ev.name }}</h2>
                        <p class="muted">{{ ev.venue }}{{ ev.city ? ', ' + ev.city : '' }} · <span class="mono">{{ ev.eventDate | date: 'EEE, MMM d, y · HH:mm' }}</span></p>
                      </div>
                    </div>
                    <div class="ev-stats">
                      <div>
                        <span class="stat-k">Sold</span>
                        <strong class="mono">{{ ev.ticketsSold }} / {{ ev.totalCapacity }}</strong>
                      </div>
                      <div>
                        <span class="stat-k">Available</span>
                        <strong class="mono">{{ ev.availableTickets }}</strong>
                      </div>
                      <div>
                        <span class="stat-k">Revenue</span>
                        <strong class="mono">{{ ev.revenue | currency: 'INR' : 'symbol' : '1.0-0' }}</strong>
                      </div>
                    </div>
                  </div>

                  @if (ev.status === 'REJECTED' && ev.rejectionReason) {
                    <div class="alert alert-error" style="margin-top: 0.75rem;">
                      Rejected by Admin: {{ ev.rejectionReason }}
                    </div>
                  }

                  @if (ev.inventories.length > 0) {
                    <div class="tiers-bar">
                      @for (tier of ev.inventories; track tier.inventoryId) {
                        <span class="tier-chip mono">
                          {{ tier.ticketTypeName }} · {{ tier.price | currency: 'INR' : 'symbol' : '1.0-0' }} ({{ tier.availableQuantity }}/{{ tier.totalQuantity }})
                        </span>
                      }
                    </div>
                  }

                  <div class="ev-actions">
                    @if (ev.status === 'ACTIVE') {
                      <a [routerLink]="['/events', ev.id]" class="btn btn-sm">View Public Page</a>
                    }
                    @if (ev.status !== 'CANCELLED' && ev.status !== 'COMPLETED') {
                      <button type="button" class="btn btn-sm" [disabled]="!canCreateEvents()" (click)="startEdit(ev)">Edit Event</button>
                      <button type="button" class="btn btn-sm" [disabled]="!canCreateEvents()" (click)="openTierModal(ev)">Restock Tickets</button>
                    }
                    @if (ev.status === 'DRAFT' || ev.status === 'REJECTED' || ev.status === 'UNPUBLISHED') {
                      <button type="button" class="btn btn-primary btn-sm" [disabled]="!canCreateEvents()" (click)="submitForApproval(ev)">
                        Submit for Approval
                      </button>
                    }
                    @if (ev.status !== 'CANCELLED' && ev.status !== 'COMPLETED') {
                      <button type="button" class="btn btn-danger btn-sm" (click)="cancelEvent(ev)">Cancel Event</button>
                    }
                    <button type="button" class="btn btn-sm" (click)="viewEventBookings(ev.id)">Bookings ({{ ev.confirmedBookings }})</button>
                  </div>
                </article>
              }
            </div>
          }
        } @else if (tab() === 'form') {
          <div class="card panel">
            <h2>{{ editingEventId() ? 'Edit Event' : 'Create New Event' }}</h2>
            <p class="muted" style="margin-bottom: 1.25rem;">
              New host events remain hidden from public discovery until reviewed and published by a PeakPass administrator.
            </p>

            <form [formGroup]="eventForm">
              <div class="two-col">
                <div class="field">
                  <label>Event Name</label>
                  <input type="text" formControlName="name" placeholder="e.g. Indie Sunset Concert" />
                </div>
                <div class="field">
                  <label>Category</label>
                  <select formControlName="category">
                    @for (cat of categories; track cat) {
                      <option [value]="cat">{{ cat }}</option>
                    }
                  </select>
                </div>
              </div>

              <div class="two-col">
                <div class="field">
                  <label>Venue</label>
                  <input type="text" formControlName="venue" placeholder="e.g. Mahalaxmi Lawns" />
                </div>
                <div class="field">
                  <label>City</label>
                  <input type="text" formControlName="city" placeholder="e.g. Mumbai" />
                </div>
              </div>

              <div class="two-col">
                <div class="field">
                  <label>Event Date &amp; Time</label>
                  <input type="datetime-local" formControlName="eventDate" />
                </div>
                <div class="field">
                  <label>Booking Opens At (optional)</label>
                  <input type="datetime-local" formControlName="bookingOpensAt" />
                </div>
              </div>

              <div class="field">
                <label for="hostBannerFile">Event Banner Image (from Device or Gallery)</label>
                <div class="upload-box">
                  <input
                    id="hostBannerFile"
                    type="file"
                    accept="image/*"
                    [disabled]="uploadingImage()"
                    (change)="onEventImageSelected($event)" />
                  <span class="muted upload-hint">
                    {{ uploadingImage() ? 'Uploading image…' : 'Select JPG, PNG, WebP or GIF from device or gallery (max 5 MB)' }}
                  </span>
                </div>
                @if (uploadError()) {
                  <span class="field-error">{{ uploadError() }}</span>
                }
                @if (eventForm.controls.bannerUrl.value) {
                  <div class="upload-preview">
                    <img [src]="previewImageUrl(eventForm.controls.bannerUrl.value)" alt="Event banner preview" />
                    <button type="button" class="btn btn-sm btn-danger" (click)="clearEventImage()">Remove Image</button>
                  </div>
                }
              </div>

              <div class="field">
                <label>Description</label>
                <textarea rows="3" formControlName="description" placeholder="Event schedule, artists, entry instructions..."></textarea>
              </div>

              <div class="tiers-builder">
                <div class="builder-head">
                  <h3>{{ editingEventId() ? 'Ticket Pricing & Total Capacity' : 'Initial Ticket Tiers' }}</h3>
                  <button type="button" class="btn btn-sm" (click)="addTierRow()">+ Add Tier</button>
                </div>
                <div formArrayName="ticketTiers">
                  @for (group of ticketTiersArray.controls; track $index) {
                    <div class="tier-form-row" [formGroupName]="$index">
                      <input type="text" formControlName="ticketTypeName" placeholder="Tier name (e.g. General Admission)" />
                      <input type="number" step="0.01" formControlName="price" placeholder="Price INR" />
                      <input type="number" min="1" formControlName="quantity" placeholder="Total capacity" />
                      <button
                        type="button"
                        class="btn btn-danger btn-sm"
                        [disabled]="ticketTiersArray.length <= 1 || !!group.value.ticketTypeId"
                        (click)="removeTierRow($index)">
                        Remove
                      </button>
                    </div>
                  }
                </div>
              </div>

              <div class="ev-actions" style="margin-top: 1.5rem;">
                @if (!editingEventId() || editingEventStatus() !== 'ACTIVE') {
                  <button
                    type="button"
                    class="btn"
                    [disabled]="eventForm.invalid || saving() || !canCreateEvents()"
                    (click)="saveEvent(false)">
                    {{ saving() ? 'Saving…' : 'Save as Draft' }}
                  </button>
                }
                <button
                  type="button"
                  class="btn btn-primary"
                  [disabled]="eventForm.invalid || saving() || !canCreateEvents()"
                  (click)="saveEvent(true)">
                  {{ saving() ? 'Saving…' : (editingEventStatus() === 'ACTIVE' ? 'Save Published Changes' : 'Submit for Admin Approval') }}
                </button>
                @if (editingEventId()) {
                  <button type="button" class="btn" (click)="resetForm()">Cancel Edit</button>
                }
              </div>
            </form>
          </div>
        } @else {
          <app-ticket-verifier (verified)="loadBookings()" />

          <div class="card panel" style="margin-bottom: 1rem;">
            <div class="filter-bar">
              <label for="hostEventFilter">Filter by Event:</label>
              <select id="hostEventFilter" [(ngModel)]="selectedBookingEventId" (ngModelChange)="loadBookings()">
                <option [ngValue]="null">All My Events</option>
                @for (ev of dashboard()?.events ?? []; track ev.id) {
                  <option [ngValue]="ev.id">{{ ev.name }}</option>
                }
              </select>
            </div>
          </div>

          @if (bookings().length === 0) {
            <div class="card empty-box">No customer bookings recorded for the selected scope yet.</div>
          } @else {
            <div class="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Booking Ref</th>
                    <th>Customer</th>
                    <th>Event</th>
                    <th>Tier × Qty</th>
                    <th>Amount</th>
                    <th>Booking</th>
                    <th>Payment</th>
                  </tr>
                </thead>
                <tbody>
                  @for (b of bookings(); track b.id) {
                    <tr>
                      <td class="mono">{{ b.bookingReference }}</td>
                      <td>
                        <div>{{ b.userFullName }}</div>
                        <div class="muted" style="font-size: 0.78rem;">{{ b.userEmail }}</div>
                      </td>
                      <td>{{ b.eventName }}</td>
                      <td>{{ b.ticketTypeName }} × {{ b.quantity }}</td>
                      <td class="mono">{{ b.totalAmount | currency: 'INR' : 'symbol' : '1.2-2' }}</td>
                      <td><app-status-badge [status]="b.status" /></td>
                      <td>
                        <app-status-badge [status]="b.paymentStatus || 'N/A'" />
                        @if (b.refundStatus && b.refundStatus !== 'NONE') {
                          <div class="muted" style="font-size: 0.75rem; margin-top: 0.2rem;">
                            Refund: <span class="mono">{{ b.refundStatus }}</span>
                          </div>
                        }
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        }
      </div>
    </section>

    @if (tierTargetEvent(); as target) {
      <div class="modal-backdrop" (click)="tierTargetEvent.set(null)">
        <div class="modal-card card" role="dialog" aria-modal="true" (click)="$event.stopPropagation()">
          <h2 style="margin-top: 0;">Add / Restock Tier — {{ target.name }}</h2>
          <form [formGroup]="tierModalForm" (ngSubmit)="submitTierModal()">
            <div class="field">
              <label>Tier Name</label>
              <input type="text" formControlName="ticketTypeName" placeholder="e.g. VIP Pass" />
            </div>
            <div class="two-col">
              <div class="field">
                <label>Price (INR)</label>
                <input type="number" step="0.01" formControlName="price" />
              </div>
              <div class="field">
                <label>Quantity to Add</label>
                <input type="number" min="1" formControlName="quantity" />
              </div>
            </div>
            <div class="field">
              <label>Description (optional)</label>
              <input type="text" formControlName="description" placeholder="Seating or pass perks" />
            </div>
            <div class="ev-actions">
              <button type="submit" class="btn btn-primary" [disabled]="tierModalForm.invalid">Save Tier</button>
              <button type="button" class="btn" (click)="tierTargetEvent.set(null)">Close</button>
            </div>
          </form>
        </div>
      </div>
    }
  `,
  styles: [`
    .page-head {
      display: flex;
      justify-content: space-between;
      align-items: flex-end;
      gap: 1rem;
      flex-wrap: wrap;
      margin-bottom: 1.5rem;
    }
    .page-head h1 { margin: 0.25rem 0 0; }
    .kpi-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
      gap: 1rem;
      margin-bottom: 1.5rem;
    }
    .kpi-card {
      padding: 1.15rem 1.25rem;
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }
    .kpi-label { font-size: 0.78rem; color: var(--text-secondary); text-transform: uppercase; letter-spacing: 0.06em; }
    .kpi-val { font-size: 1.65rem; }
    .kpi-sub { font-size: 0.78rem; color: var(--muted); }
    .tabs {
      display: flex;
      gap: 0.55rem;
      margin-bottom: 1.5rem;
      border-bottom: 1px solid var(--border);
      padding-bottom: 0.85rem;
      flex-wrap: wrap;
    }
    .tab-btn {
      padding: 0.5rem 1.05rem;
      border: 1px solid var(--border-strong);
      background: var(--surface);
      color: var(--text-secondary);
      font-family: var(--font-sans);
      font-weight: 600;
      font-size: 0.85rem;
      cursor: pointer;
      border-radius: 8px;
    }
    .tab-btn.active {
      background: var(--accent-gradient);
      color: #fff;
      border-color: transparent;
    }
    .event-stack { display: flex; flex-direction: column; gap: 1rem; }
    .host-event-card { padding: 1.35rem; }
    .ev-top {
      display: flex;
      justify-content: space-between;
      gap: 1.5rem;
      flex-wrap: wrap;
    }
    .ev-thumb {
      width: 76px;
      height: 54px;
      object-fit: cover;
      border-radius: 8px;
      border: 1px solid var(--border-strong);
      flex-shrink: 0;
    }
    .upload-box {
      display: flex;
      flex-direction: column;
      gap: 0.4rem;
      padding: 0.75rem 0.9rem;
      background: var(--bg-elevated);
      border: 1px dashed var(--border-strong);
      border-radius: 8px;
    }
    .upload-box input[type="file"] {
      border: none;
      padding: 0;
      background: transparent;
      color: var(--text-secondary);
      font-size: 0.85rem;
    }
    .upload-hint { font-size: 0.76rem; }
    .upload-preview {
      display: flex;
      align-items: center;
      gap: 0.9rem;
      margin-top: 0.65rem;
    }
    .upload-preview img {
      width: 112px;
      height: 68px;
      object-fit: cover;
      border-radius: 8px;
      border: 1px solid var(--border-strong);
    }
    .meta-line { display: flex; align-items: center; gap: 0.75rem; margin-bottom: 0.35rem; }
    .host-event-card h2 { margin: 0 0 0.25rem; font-size: 1.25rem; }
    .ev-stats { display: flex; gap: 1.5rem; align-items: center; }
    .stat-k { display: block; font-size: 0.72rem; color: var(--muted); text-transform: uppercase; }
    .tiers-bar { display: flex; flex-wrap: wrap; gap: 0.5rem; margin-top: 0.9rem; }
    .tier-chip {
      font-size: 0.78rem;
      padding: 0.25rem 0.65rem;
      background: var(--bg-elevated);
      border: 1px solid var(--border);
      border-radius: 6px;
    }
    .ev-actions { display: flex; gap: 0.6rem; flex-wrap: wrap; margin-top: 1rem; }
    .panel { padding: 1.5rem; }
    .two-col { display: grid; grid-template-columns: 1fr 1fr; gap: 1rem; }
    .field { margin-bottom: 1rem; }
    .field label { display: block; font-size: 0.83rem; color: var(--text-secondary); margin-bottom: 0.35rem; }
    .field input, .field select, .field textarea, .filter-bar select {
      width: 100%;
      padding: 0.65rem 0.85rem;
      background: var(--bg-elevated);
      border: 1px solid var(--border-strong);
      border-radius: 8px;
      color: var(--text);
      font-family: var(--font-sans);
    }
    .tiers-builder { margin-top: 1rem; padding-top: 1rem; border-top: 1px solid var(--border); }
    .builder-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 0.75rem; }
    .tier-form-row {
      display: grid;
      grid-template-columns: 2fr 1fr 1fr auto;
      gap: 0.6rem;
      margin-bottom: 0.6rem;
    }
    .tier-form-row input {
      padding: 0.55rem 0.75rem;
      background: var(--bg-elevated);
      border: 1px solid var(--border-strong);
      border-radius: 8px;
      color: var(--text);
    }
    .filter-bar { display: flex; align-items: center; gap: 0.85rem; }
    .filter-bar select { max-width: 320px; }
    .empty-box { padding: 2rem; text-align: center; }
    .modal-backdrop {
      position: fixed;
      inset: 0;
      background: rgba(5, 5, 10, 0.78);
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 1rem;
      z-index: 90;
    }
    .modal-card { width: 100%; max-width: 480px; padding: 1.5rem; }
    @media (max-width: 760px) {
      .two-col, .tier-form-row { grid-template-columns: 1fr; }
    }
  `]
})
export class HostDashboardComponent implements OnInit {
  readonly auth = inject(AuthService);
  private readonly hostService = inject(HostService);
  private readonly mediaUpload = inject(MediaUploadService);
  private readonly fb = inject(FormBuilder);

  readonly categories = PEAKPASS_CATEGORIES;
  readonly tab = signal<'events' | 'form' | 'bookings'>('events');
  readonly dashboard = signal<HostDashboardResponse | null>(null);
  readonly bookings = signal<AdminBookingDetail[]>([]);
  readonly loading = signal(true);
  readonly saving = signal(false);
  readonly uploadingImage = signal(false);
  readonly editingEventId = signal<number | null>(null);
  readonly editingEventStatus = signal<string | null>(null);
  readonly tierTargetEvent = signal<HostEventSummary | null>(null);
  readonly feedback = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly uploadError = signal<string | null>(null);

  selectedBookingEventId: number | null = null;

  readonly eventForm = this.fb.nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(200)]],
    category: ['Music Concerts', Validators.required],
    venue: ['', [Validators.required, Validators.maxLength(255)]],
    city: ['', [Validators.required, Validators.maxLength(100)]],
    eventDate: ['', Validators.required],
    bookingOpensAt: [''],
    bannerUrl: [''],
    description: [''],
    ticketTiers: this.fb.array([this.buildTierGroup('General Admission', 499, 50)])
  });

  readonly tierModalForm = this.fb.nonNullable.group({
    ticketTypeName: ['', Validators.required],
    price: [499, [Validators.required, Validators.min(0)]],
    quantity: [50, [Validators.required, Validators.min(1)]],
    description: ['']
  });

  get ticketTiersArray(): FormArray {
    return this.eventForm.controls.ticketTiers;
  }

  ngOnInit(): void {
    this.auth.refreshMe().subscribe({ error: () => {} });
    this.loadDashboard();
  }

  canCreateEvents(): boolean {
    return this.auth.isAdmin() || this.auth.isEmailVerified();
  }

  onEmailVerified(): void {
    this.feedback.set('Email verified successfully. You can now create and publish events.');
  }

  loadDashboard(allowRetry = true): void {
    this.loading.set(true);
    this.hostService.getDashboard().subscribe({
      next: (dash) => {
        this.dashboard.set(dash);
        this.loading.set(false);
      },
      error: (err) => {
        const status = (err as { status?: number })?.status;
        if (allowRetry && status === 403) {
          this.auth.refreshSession().subscribe({
            next: () => this.loadDashboard(false),
            error: () => {
              this.error.set(extractErrorMessage(err));
              this.loading.set(false);
            }
          });
          return;
        }
        this.error.set(extractErrorMessage(err));
        this.loading.set(false);
      }
    });
  }

  openCreateForm(): void {
    this.resetForm();
    this.tab.set('form');
  }

  onEventImageSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;

    this.uploadError.set(null);
    this.uploadingImage.set(true);
    this.mediaUpload.uploadImage(file).subscribe({
      next: (uploaded) => {
        this.uploadingImage.set(false);
        this.eventForm.patchValue({ bannerUrl: uploaded.url });
      },
      error: (err) => {
        this.uploadingImage.set(false);
        this.uploadError.set(extractErrorMessage(err, 'Could not upload image.'));
        input.value = '';
      }
    });
  }

  clearEventImage(): void {
    this.eventForm.patchValue({ bannerUrl: '' });
    this.uploadError.set(null);
  }

  previewImageUrl(url: string): string {
    return resolveMediaUrl(url);
  }

  startEdit(ev: HostEventSummary): void {
    this.clearMessages();
    this.editingEventId.set(ev.id);
    this.editingEventStatus.set(ev.status);
    this.eventForm.patchValue({
      name: ev.name,
      category: ev.category || 'Music Concerts',
      venue: ev.venue,
      city: ev.city || '',
      eventDate: ev.eventDate.slice(0, 16),
      bookingOpensAt: ev.bookingOpensAt ? ev.bookingOpensAt.slice(0, 16) : '',
      bannerUrl: ev.bannerUrl || '',
      description: ev.description || ''
    });
    this.ticketTiersArray.clear();
    if (ev.inventories.length > 0) {
      for (const inv of ev.inventories) {
        this.ticketTiersArray.push(
          this.buildTierGroup(inv.ticketTypeName, Number(inv.price), inv.totalQuantity, inv.ticketTypeId)
        );
      }
    } else {
      this.ticketTiersArray.push(this.buildTierGroup('General Admission', 499, 50));
    }
    this.tab.set('form');
  }

  resetForm(): void {
    this.editingEventId.set(null);
    this.editingEventStatus.set(null);
    this.eventForm.patchValue({
      name: '',
      category: 'Music Concerts',
      venue: '',
      city: '',
      eventDate: '',
      bookingOpensAt: '',
      bannerUrl: '',
      description: ''
    });
    this.ticketTiersArray.clear();
    this.ticketTiersArray.push(this.buildTierGroup('General Admission', 499, 50));
  }

  addTierRow(): void {
    this.ticketTiersArray.push(this.buildTierGroup('', 799, 25));
  }

  removeTierRow(index: number): void {
    if (this.ticketTiersArray.length > 1) {
      this.ticketTiersArray.removeAt(index);
    }
  }

  saveEvent(submitForApproval: boolean): void {
    if (this.eventForm.invalid) return;
    this.clearMessages();
    this.saving.set(true);

    const raw = this.eventForm.getRawValue();
    const isoLocal = raw.eventDate.length === 16 ? `${raw.eventDate}:00` : raw.eventDate;
    const isoOpensAt = raw.bookingOpensAt
      ? (raw.bookingOpensAt.length === 16 ? `${raw.bookingOpensAt}:00` : raw.bookingOpensAt)
      : null;
    const payload = {
      name: raw.name,
      description: raw.description || undefined,
      venue: raw.venue,
      city: raw.city,
      eventDate: isoLocal,
      bookingOpensAt: isoOpensAt,
      category: raw.category,
      bannerUrl: raw.bannerUrl || undefined,
      submitForApproval,
      ticketTiers: raw.ticketTiers.map((t) => ({
        ticketTypeId: t.ticketTypeId ? Number(t.ticketTypeId) : undefined,
        ticketTypeName: String(t.ticketTypeName),
        price: Number(t.price),
        quantity: Number(t.quantity)
      }))
    };

    const editId = this.editingEventId();
    const req$ = editId
      ? this.hostService.updateEvent(editId, payload)
      : this.hostService.createEvent(payload);

    req$.subscribe({
      next: (saved) => {
        this.saving.set(false);
        this.feedback.set(
          saved.status === 'ACTIVE'
            ? `Updated published event "${saved.name}".`
            : submitForApproval
              ? `Submitted "${saved.name}" for admin approval.`
              : `Saved "${saved.name}" as draft.`
        );
        this.resetForm();
        this.tab.set('events');
        this.loadDashboard();
      },
      error: (err) => {
        this.saving.set(false);
        this.error.set(extractErrorMessage(err));
      }
    });
  }

  submitForApproval(ev: HostEventSummary): void {
    this.clearMessages();
    this.hostService.submitEventForApproval(ev.id).subscribe({
      next: (updated) => {
        this.feedback.set(`Submitted "${updated.name}" for admin approval.`);
        this.loadDashboard();
      },
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  cancelEvent(ev: HostEventSummary): void {
    this.clearMessages();
    this.hostService.cancelEvent(ev.id).subscribe({
      next: (updated) => {
        this.feedback.set(`Cancelled "${updated.name}".`);
        this.loadDashboard();
      },
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  openTierModal(ev: HostEventSummary): void {
    this.tierTargetEvent.set(ev);
    this.tierModalForm.reset({ ticketTypeName: '', price: 499, quantity: 50, description: '' });
  }

  submitTierModal(): void {
    const target = this.tierTargetEvent();
    if (!target || this.tierModalForm.invalid) return;
    this.clearMessages();
    const val = this.tierModalForm.getRawValue();
    this.hostService
      .upsertTicketTier(target.id, {
        ticketTypeName: val.ticketTypeName,
        description: val.description || undefined,
        price: Number(val.price),
        quantity: Number(val.quantity)
      })
      .subscribe({
        next: (inv) => {
          this.tierTargetEvent.set(null);
          this.feedback.set(`Updated ${inv.ticketTypeName}: ${inv.availableQuantity}/${inv.totalQuantity} available.`);
          this.loadDashboard();
        },
        error: (err) => this.error.set(extractErrorMessage(err))
      });
  }

  viewEventBookings(eventId: number): void {
    this.selectedBookingEventId = eventId;
    this.loadBookings();
  }

  loadBookings(): void {
    this.tab.set('bookings');
    this.clearMessages();
    this.hostService.getHostBookings(this.selectedBookingEventId ?? undefined).subscribe({
      next: (list) => this.bookings.set(list),
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  private buildTierGroup(name: string, price: number, quantity: number, ticketTypeId?: number) {
    return this.fb.group({
      ticketTypeId: [ticketTypeId ?? null],
      ticketTypeName: [name, Validators.required],
      price: [price, [Validators.required, Validators.min(0)]],
      quantity: [quantity, [Validators.required, Validators.min(1)]]
    });
  }

  private clearMessages(): void {
    this.feedback.set(null);
    this.error.set(null);
  }
}

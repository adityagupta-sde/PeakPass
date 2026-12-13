import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { CurrencyPipe, DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { BookingService } from '../../core/services/booking.service';
import { BookingResponse } from '../../core/models/peakpass.models';
import { StatusBadgeComponent } from '../../shared/components/status-badge.component';
import { resolveEventPoster } from '../../core/data/event-catalog.util';
import { extractErrorMessage } from '../../core/utils/error.util';

@Component({
  selector: 'app-my-bookings',
  standalone: true,
  imports: [RouterLink, CurrencyPipe, DatePipe, StatusBadgeComponent],
  template: `
    <section class="page-shell">
      <div class="container">
        <div class="head-row">
          <div>
            <span class="eyebrow">Your Tickets</span>
            <h1>My Bookings</h1>
          </div>
          <a routerLink="/events" class="btn btn-primary">Explore Events</a>
        </div>

        @if (actionMessage()) {
          <div class="alert alert-success">{{ actionMessage() }}</div>
        }
        @if (error()) {
          <div class="alert alert-error">{{ error() }}</div>
        }

        @if (loading()) {
          <div class="booking-list">
            @for (n of [1, 2]; track n) {
              <div class="skeleton-card" style="height: 132px;">
                <div class="skeleton-block" style="height: 100%;"></div>
              </div>
            }
          </div>
        } @else {
          <div class="section">
            <h2>Upcoming Bookings</h2>
            @if (upcomingBookings().length === 0) {
              <div class="card empty-box">
                <p>No upcoming confirmed bookings.</p>
                <a routerLink="/events" class="btn btn-sm">Browse Events</a>
              </div>
            } @else {
              <div class="booking-list">
                @for (b of upcomingBookings(); track b.id) {
                  <article class="card booking-row">
                    <div class="booking-main">
                      <img [src]="posterFor(b)" [alt]="b.eventName" class="thumb" />
                      <div class="booking-info">
                        <div class="id-line">
                          <span class="mono ref">{{ b.bookingReference }}</span>
                          <span class="mono booked-on">Booked {{ b.createdAt | date: 'MMM d, y' }}</span>
                        </div>
                        <h3>{{ b.eventName }}</h3>
                        <p class="muted">
                          {{ b.venue }} · {{ b.eventDate | date: 'MMM d, y · HH:mm' }}
                        </p>
                        <p class="tier-meta">
                          {{ b.ticketTypeName }} × {{ b.quantity }} ticket(s)
                        </p>
                        @if (b.userFullName) {
                          <p class="muted" style="margin-top: 0.2rem;">
                            Ticket Holder: <strong style="color: var(--text);">{{ b.userFullName }}</strong>
                          </p>
                        }
                      </div>
                    </div>
                    <div class="right-col">
                      <div class="top-badges">
                        <strong class="mono amount">{{ b.totalAmount | currency: 'INR' : 'symbol' : '1.2-2' }}</strong>
                        <app-status-badge [status]="b.status" />
                      </div>
                      <div class="row-actions">
                        <a [routerLink]="['/bookings', b.id, 'confirmation']" class="btn btn-sm">View Pass</a>
                        <button
                          type="button"
                          class="btn btn-danger btn-sm"
                          [disabled]="cancellingId() === b.id"
                          (click)="cancelBooking(b)">
                          {{ cancellingId() === b.id ? 'Cancelling…' : 'Cancel Booking' }}
                        </button>
                      </div>
                    </div>
                  </article>
                }
              </div>
            }
          </div>

          <div class="section" style="margin-top: 2.75rem;">
            <h2>Past &amp; Cancelled Bookings</h2>
            @if (pastBookings().length === 0) {
              <div class="card empty-box">No past or cancelled bookings yet.</div>
            } @else {
              <div class="booking-list">
                @for (b of pastBookings(); track b.id) {
                  <article class="card booking-row">
                    <div class="booking-main">
                      <img [src]="posterFor(b)" [alt]="b.eventName" class="thumb" />
                      <div class="booking-info">
                        <div class="id-line">
                          <span class="mono ref">{{ b.bookingReference }}</span>
                          <span class="mono booked-on">Booked {{ b.createdAt | date: 'MMM d, y' }}</span>
                        </div>
                        <h3>{{ b.eventName }}</h3>
                        <p class="muted">
                          {{ b.venue }} · {{ b.eventDate | date: 'MMM d, y · HH:mm' }}
                        </p>
                        <p class="tier-meta">
                          {{ b.ticketTypeName }} × {{ b.quantity }} ticket(s)
                        </p>
                        @if (b.userFullName) {
                          <p class="muted" style="margin-top: 0.2rem;">
                            Ticket Holder: <strong style="color: var(--text);">{{ b.userFullName }}</strong>
                          </p>
                        }
                        @if (b.status === 'CANCELLED') {
                          <p class="muted" style="margin-top: 0.25rem; font-size: 0.85rem;">
                            Refund Status: <strong style="color: var(--text);">{{ b.refundStatus || 'PENDING' }}</strong>
                            @if (b.refundMessage) {
                              · {{ b.refundMessage }}
                            }
                          </p>
                        }
                      </div>
                    </div>
                    <div class="right-col">
                      <div class="top-badges">
                        <strong class="mono amount">{{ b.totalAmount | currency: 'INR' : 'symbol' : '1.2-2' }}</strong>
                        <app-status-badge [status]="b.status" />
                      </div>
                      <div class="row-actions">
                        <a [routerLink]="['/bookings', b.id, 'confirmation']" class="btn btn-sm">Details</a>
                      </div>
                    </div>
                  </article>
                }
              </div>
            }
          </div>
        }
      </div>
    </section>
  `,
  styles: [`
    .head-row {
      display: flex;
      justify-content: space-between;
      align-items: flex-end;
      gap: 1rem;
      margin-bottom: 1.75rem;
      flex-wrap: wrap;
    }
    .head-row h1 {
      margin: 0.2rem 0 0;
      font-size: clamp(1.8rem, 3vw, 2.3rem);
    }
    .section h2 {
      font-size: 1.35rem;
      margin-bottom: 1rem;
    }
    .booking-list {
      display: flex;
      flex-direction: column;
      gap: 1rem;
    }
    .booking-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 1.25rem;
      padding: 1.15rem 1.35rem;
      flex-wrap: wrap;
      border-color: var(--border);
    }
    .booking-main {
      display: flex;
      align-items: center;
      gap: 1.15rem;
      flex: 1 1 360px;
    }
    .thumb {
      width: 118px;
      height: 82px;
      object-fit: cover;
      border-radius: 8px;
      border: 1px solid var(--border);
      flex-shrink: 0;
      background: var(--bg-elevated);
    }
    .id-line {
      display: flex;
      align-items: center;
      gap: 0.75rem;
      flex-wrap: wrap;
    }
    .ref {
      font-size: 0.78rem;
      color: var(--accent-bright);
      font-weight: 600;
    }
    .booked-on {
      font-size: 0.74rem;
      color: var(--muted);
    }
    .booking-info h3 {
      margin: 0.25rem 0;
      font-size: 1.18rem;
    }
    .booking-info p {
      margin: 0.15rem 0 0;
      font-size: 0.87rem;
    }
    .tier-meta {
      color: var(--text-secondary);
      font-weight: 500;
    }
    .right-col {
      display: flex;
      flex-direction: column;
      align-items: flex-end;
      gap: 0.7rem;
    }
    .top-badges {
      display: flex;
      align-items: center;
      gap: 0.75rem;
    }
    .amount {
      font-size: 1.05rem;
    }
    .row-actions {
      display: flex;
      gap: 0.55rem;
    }
    .empty-box {
      padding: 1.5rem;
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 1rem;
      color: var(--muted);
      flex-wrap: wrap;
    }
    .empty-box p { margin: 0; }
    @media (max-width: 640px) {
      .right-col {
        width: 100%;
        flex-direction: row;
        justify-content: space-between;
        align-items: center;
      }
      .thumb {
        width: 88px;
        height: 66px;
      }
    }
  `]
})
export class MyBookingsComponent implements OnInit {
  private readonly bookingService = inject(BookingService);

  readonly bookings = signal<BookingResponse[]>([]);
  readonly loading = signal(true);
  readonly cancellingId = signal<number | null>(null);
  readonly error = signal<string | null>(null);
  readonly actionMessage = signal<string | null>(null);

  readonly upcomingBookings = computed(() => {
    const now = Date.now();
    return this.bookings().filter(
      (b) => b.status === 'CONFIRMED' && new Date(b.eventDate).getTime() > now
    );
  });

  readonly pastBookings = computed(() => {
    const now = Date.now();
    return this.bookings().filter(
      (b) => b.status !== 'CONFIRMED' || new Date(b.eventDate).getTime() <= now
    );
  });

  ngOnInit(): void {
    this.loadBookings();
  }

  posterFor(booking: BookingResponse): string {
    return resolveEventPoster(booking.eventName, null, booking.eventBannerUrl);
  }

  cancelBooking(booking: BookingResponse): void {
    this.cancellingId.set(booking.id);
    this.error.set(null);
    this.actionMessage.set(null);

    this.bookingService.cancelBooking(booking.id).subscribe({
      next: (updated) => {
        this.cancellingId.set(null);
        this.bookings.update((list) => list.map((b) => (b.id === updated.id ? updated : b)));
        this.actionMessage.set(
          updated.refundMessage ||
            'Your ticket has been cancelled successfully. Your refund will be initiated to your original payment method within 24 hours. The actual credit time may depend on your bank or payment provider.'
        );
      },
      error: (err) => {
        this.cancellingId.set(null);
        this.error.set(extractErrorMessage(err));
      }
    });
  }

  private loadBookings(): void {
    this.loading.set(true);
    this.bookingService.getMyBookings().subscribe({
      next: (list) => {
        this.bookings.set(list);
        this.loading.set(false);
      },
      error: (err) => {
        this.error.set(extractErrorMessage(err));
        this.loading.set(false);
      }
    });
  }
}

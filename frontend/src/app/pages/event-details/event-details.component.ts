import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { CurrencyPipe, DatePipe, Location } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { catchError, forkJoin, of, switchMap } from 'rxjs';
import { EventService } from '../../core/services/event.service';
import { ReservationService } from '../../core/services/reservation.service';
import { AuthService } from '../../core/services/auth.service';
import { EventDetails, EventSummary, InventoryAvailability, RedisAvailability } from '../../core/models/peakpass.models';
import { StatusBadgeComponent } from '../../shared/components/status-badge.component';
import {
  displayCategory,
  fallbackPosterPlaceholder,
  resolveEventPoster,
  resolveLocalCatalogImage
} from '../../core/data/event-catalog.util';
import { extractErrorMessage } from '../../core/utils/error.util';

@Component({
  selector: 'app-event-details',
  standalone: true,
  imports: [FormsModule, RouterLink, DatePipe, CurrencyPipe, StatusBadgeComponent],
  template: `
    <section class="page-shell">
      <div class="container">
        <a routerLink="/events" class="back-link">← Back to Explore Events</a>

        @if (displayHeader(); as header) {
          <div class="hero-banner card">
            <div class="banner-media">
              <img
                [src]="posterUrl(header)"
                [alt]="header.name"
                fetchpriority="high"
                decoding="async"
                (error)="onPosterError($event, header)" />
              <div class="banner-scrim"></div>
            </div>
            <div class="banner-content">
              <div class="banner-meta">
                <span class="eyebrow">{{ categoryLabel(header) }}</span>
                <div class="tag-group">
                  <app-status-badge [status]="liveVerified() ? header.primaryTag : 'SYNCING'" />
                  @if (liveVerified() && header.urgencyTag) {
                    <app-status-badge [status]="header.urgencyTag" />
                  }
                </div>
              </div>
              <h1>{{ header.name }}</h1>
              <div class="event-facts">
                <span>{{ header.venue }}{{ header.city ? ', ' + header.city : '' }}</span>
                <span aria-hidden="true">·</span>
                <span class="mono">{{ header.eventDate | date: 'EEEE, MMMM d, y · HH:mm' }}</span>
                @if (header.hostName) {
                  <span aria-hidden="true">·</span>
                  <span>Hosted by {{ header.hostName }}</span>
                }
                <span aria-hidden="true">·</span>
                @if (liveVerified() && event(); as liveEv) {
                  <span class="mono">{{ totalLiveAvailable(liveEv) }} / {{ liveEv.totalCapacity }} tickets left</span>
                } @else {
                  <span class="mono">Verifying live availability…</span>
                }
              </div>
              @if (header.description) {
                <p class="desc">{{ header.description }}</p>
              }
            </div>
          </div>
        }

        @if (!liveVerified() && error()) {
          <div class="alert alert-error" style="display: flex; justify-content: space-between; align-items: center; gap: 1rem; flex-wrap: wrap;">
            <span>{{ error() }} Live booking is paused until availability is verified from the server.</span>
            <button type="button" class="btn btn-primary btn-sm" (click)="retryLoadDetails()">Retry Live Availability</button>
          </div>
        } @else if (!liveVerified()) {
          <div class="card empty-box">
            <strong style="display: block; margin-bottom: 0.35rem;">Connecting to booking server…</strong>
            <span class="muted">Waking up backend service to load live ticket pricing and seat availability.</span>
            <div class="skeleton-block" style="height: 16px; width: 55%; margin-top: 1rem; border-radius: 4px;"></div>
            <div class="skeleton-block" style="height: 16px; width: 38%; margin-top: 0.55rem; border-radius: 4px;"></div>
          </div>
        } @else if (event(); as ev) {

          <div class="booking-layout">
            <div class="tiers-col">
              <span class="eyebrow">Ticket Tiers</span>
              <h2>Select Your Pass</h2>

              @if (ev.inventories.length === 0) {
                <div class="card empty-box">No ticket tiers have been released for this event yet.</div>
              } @else {
                <div class="tier-list">
                  @for (tier of ev.inventories; track tier.inventoryId) {
                    <label
                      class="card tier-row"
                      [class.selected]="selectedTier()?.ticketTypeId === tier.ticketTypeId"
                      [class.sold-out]="liveAvailableFor(tier) < 1 && liveHeldFor(tier) < 1">
                      <input
                        type="radio"
                        name="ticketTier"
                        [value]="tier.ticketTypeId"
                        [checked]="selectedTier()?.ticketTypeId === tier.ticketTypeId"
                        [disabled]="liveAvailableFor(tier) < 1 && liveHeldFor(tier) < 1"
                        (change)="selectTier(tier)" />
                      <div class="tier-info">
                        <strong>{{ tier.ticketTypeName }}</strong>
                        <div class="tier-breakdown mono">
                          <span>Total: {{ liveTotalFor(tier) }}</span>
                          <span>· Sold: {{ liveSoldFor(tier) }}</span>
                          @if (liveHeldFor(tier) > 0) {
                            <span class="held-chip">· Held: {{ liveHeldFor(tier) }}</span>
                          }
                          <span class="avail-chip">· Available Now: {{ liveAvailableFor(tier) }}</span>
                        </div>
                      </div>
                      <span class="mono tier-price">
                        {{ tier.price | currency: 'INR' : 'symbol' : '1.0-0' }}
                      </span>
                    </label>
                  }
                </div>
              }
            </div>

            <aside class="card checkout-box">
              <span class="eyebrow">Order Summary</span>
              <h3>Reserve Tickets</h3>

              @if (reserveError()) {
                <div class="alert alert-error">{{ reserveError() }}</div>
              }

              @if (selectedTier(); as tier) {
                <div class="summary-line">
                  <span>Ticket Type</span>
                  <strong>{{ tier.ticketTypeName }}</strong>
                </div>
                <div class="summary-line">
                  <span>Price per Ticket</span>
                  <span class="mono">{{ tier.price | currency: 'INR' : 'symbol' : '1.2-2' }}</span>
                </div>

                <div class="availability-panel">
                  <div class="avail-metrics">
                    <div class="metric-cell">
                      <span class="metric-label">Total Tickets</span>
                      <strong class="mono">{{ liveTotalFor(tier) }}</strong>
                    </div>
                    <div class="metric-cell">
                      <span class="metric-label">Tickets Sold</span>
                      <strong class="mono">{{ liveSoldFor(tier) }}</strong>
                    </div>
                    <div class="metric-cell">
                      <span class="metric-label">Temporarily Held</span>
                      <strong class="mono" [class.held-highlight]="liveHeldFor(tier) > 0">{{ liveHeldFor(tier) }}</strong>
                    </div>
                    <div class="metric-cell">
                      <span class="metric-label">Available Now</span>
                      <strong class="mono avail-highlight">{{ liveAvailableFor(tier) }}</strong>
                    </div>
                  </div>

                  @if (liveHeldFor(tier) > 0 && liveSoldFor(tier) === 0) {
                    <p class="avail-status-msg">
                      @if (liveAvailableFor(tier) > 0) {
                        {{ liveHeldFor(tier) }} {{ liveHeldFor(tier) === 1 ? 'ticket is' : 'tickets are' }} currently held by other users. Only {{ liveAvailableFor(tier) }} {{ liveAvailableFor(tier) === 1 ? 'ticket is' : 'tickets are' }} available right now.
                      } @else {
                        All {{ liveHeldFor(tier) }} remaining {{ liveHeldFor(tier) === 1 ? 'ticket is' : 'tickets are' }} currently held by other users.
                      }
                    </p>
                  } @else if (liveHeldFor(tier) === 0 && liveSoldFor(tier) > 0) {
                    <p class="avail-status-msg">
                      @if (liveAvailableFor(tier) > 0) {
                        Only {{ liveAvailableFor(tier) }} {{ liveAvailableFor(tier) === 1 ? 'ticket is' : 'tickets are' }} available.
                      } @else {
                        All {{ liveTotalFor(tier) }} tickets are sold out.
                      }
                    </p>
                  } @else if (liveHeldFor(tier) > 0 && liveSoldFor(tier) > 0) {
                    <p class="avail-status-msg mono">
                      {{ liveSoldFor(tier) }} {{ liveSoldFor(tier) === 1 ? 'Ticket' : 'Tickets' }} Sold · {{ liveHeldFor(tier) }} {{ liveHeldFor(tier) === 1 ? 'Ticket' : 'Tickets' }} Temporarily Held · {{ liveAvailableFor(tier) }} {{ liveAvailableFor(tier) === 1 ? 'Ticket' : 'Tickets' }} Available
                    </p>
                  }
                </div>

                <div class="qty-row">
                  <label for="qty">Quantity</label>
                  <div class="qty-stepper">
                    <button type="button" class="step-btn" (click)="adjustQuantity(-1)" [disabled]="quantity <= 1" aria-label="Decrease quantity">−</button>
                    <input
                      id="qty"
                      type="number"
                      min="1"
                      [max]="Math.max(1, liveTotalFor(tier))"
                      [(ngModel)]="quantity"
                      (ngModelChange)="onQuantityEdited()"
                      name="quantity" />
                    <button
                      type="button"
                      class="step-btn"
                      (click)="adjustQuantity(1)"
                      [disabled]="quantity >= Math.max(1, liveTotalFor(tier))"
                      aria-label="Increase quantity">+</button>
                  </div>
                </div>

                @if (quantityAdjustedNotice()) {
                  <div class="alert alert-success" style="margin-bottom: 0.75rem;">
                    {{ quantityAdjustedNotice() }}
                  </div>
                }

                @if (waitReadyAvailable()) {
                  <div class="alert alert-success" style="margin-bottom: 0.75rem;">
                    <strong>Your requested tickets are now available!</strong>
                    <div style="font-size: 0.84rem; margin-top: 0.25rem;">
                      {{ liveAvailableFor(tier) }} ticket(s) are currently open. Availability is not guaranteed until reserved.
                    </div>
                    @if (auth.isAuthenticated()) {
                      <button
                        type="button"
                        class="btn btn-primary btn-sm"
                        style="margin-top: 0.6rem;"
                        [disabled]="reserving()"
                        (click)="retryAfterWait()">
                        Retry Reservation ({{ waitTargetQuantity() }} {{ waitTargetQuantity() === 1 ? 'Ticket' : 'Tickets' }})
                      </button>
                    }
                  </div>
                } @else if (waitingForAvailability()) {
                  <div class="alert wait-banner" style="margin-bottom: 0.75rem;">
                    <div>
                      <strong>Waiting for {{ waitTargetQuantity() }} {{ waitTargetQuantity() === 1 ? 'ticket' : 'tickets' }}…</strong>
                      <div style="font-size: 0.84rem; margin-top: 0.25rem;">
                        Checking backend availability automatically every 5s. Tickets are not auto-reserved or guaranteed.
                      </div>
                    </div>
                    <button type="button" class="btn btn-sm" style="margin-top: 0.5rem;" (click)="stopWaiting()">
                      Stop Waiting
                    </button>
                  </div>
                } @else if (ev.bookable !== false && isInsufficientRequested(tier)) {
                  <div class="alert alert-error shortage-box">
                    @if (liveHeldFor(tier) > 0 && liveAvailableFor(tier) > 0) {
                      <div>
                        <strong>{{ liveHeldFor(tier) }} {{ liveHeldFor(tier) === 1 ? 'ticket is' : 'tickets are' }} currently held</strong> by other users. You can book <strong>{{ liveAvailableFor(tier) }} {{ liveAvailableFor(tier) === 1 ? 'ticket' : 'tickets' }}</strong> right now, or wait and try again for {{ quantity }}.
                      </div>
                    } @else if (liveHeldFor(tier) > 0) {
                      <div>
                        All <strong>{{ liveHeldFor(tier) }} remaining {{ liveHeldFor(tier) === 1 ? 'ticket is' : 'tickets are' }} currently held</strong> by other users. You can book <strong>0 tickets</strong> right now.
                      </div>
                    } @else if (liveAvailableFor(tier) > 0) {
                      <div>
                        You requested {{ quantity }} {{ quantity === 1 ? 'ticket' : 'tickets' }}, and you can book <strong>{{ liveAvailableFor(tier) }} {{ liveAvailableFor(tier) === 1 ? 'ticket' : 'tickets' }}</strong> right now.
                      </div>
                    } @else {
                      <div>
                        You requested {{ quantity }} {{ quantity === 1 ? 'ticket' : 'tickets' }}, and 0 tickets are currently available to book.
                      </div>
                    }
                    <div class="shortage-actions">
                      @if (liveAvailableFor(tier) > 0) {
                        <button type="button" class="btn btn-primary btn-sm" (click)="bookAvailableQuantity()">
                          Book {{ liveAvailableFor(tier) }} Available {{ liveAvailableFor(tier) === 1 ? 'Ticket' : 'Tickets' }}
                        </button>
                      }
                      @if (liveHeldFor(tier) > 0 || liveAvailableFor(tier) > 0) {
                        <button type="button" class="btn btn-sm" (click)="startWaitingForTickets()">
                          Wait and Try Again
                        </button>
                      }
                    </div>
                  </div>
                }

                <div class="summary-total">
                  <span>Total Amount</span>
                  <strong class="mono">
                    {{ (tier.price * quantity) | currency: 'INR' : 'symbol' : '1.2-2' }}
                  </strong>
                </div>

                @if (ev.bookingState === 'COMING_SOON' && ev.bookingOpensAt) {
                  <div class="alert">
                    Booking starts on <strong class="mono">{{ ev.bookingOpensAt | date: 'EEEE, MMM d, y · HH:mm' }}</strong>.
                  </div>
                } @else if (ev.bookingState === 'PAST' || ev.bookingState === 'CANCELLED') {
                  <div class="alert alert-error">
                    This event has already ended and new bookings are closed.
                  </div>
                }

                @if (auth.isAuthenticated()) {
                  <button
                    type="button"
                    class="btn btn-primary full-width"
                    [disabled]="reserving() || ev.bookingState === 'COMING_SOON' || ev.bookingState === 'PAST' || ev.bookingState === 'CANCELLED' || liveAvailableFor(tier) < 1 || isInsufficientRequested(tier)"
                    (click)="reserveTickets()">
                    @if (reserving()) {
                      Reserving Seats…
                    } @else if (ev.bookingState === 'COMING_SOON') {
                      Booking Opens Soon
                    } @else if (ev.bookingState === 'PAST' || ev.bookingState === 'CANCELLED') {
                      Booking Closed
                    } @else if (liveAvailableFor(tier) < 1 && liveHeldFor(tier) < 1) {
                      Sold Out
                    } @else if (liveAvailableFor(tier) < 1) {
                      Temporarily Held
                    } @else if (isInsufficientRequested(tier)) {
                      Adjust Quantity or Wait
                    } @else {
                      Reserve {{ quantity }} {{ quantity === 1 ? 'Ticket' : 'Tickets' }}
                    }
                  </button>
                } @else {
                  <a
                    [routerLink]="['/login']"
                    [queryParams]="{ redirect: '/events/' + ev.id }"
                    class="btn btn-primary full-width">
                    Login to Book Tickets
                  </a>
                }
                <p class="hold-note">
                  Selected seats are held for 5 minutes while you complete checkout.
                </p>
              } @else {
                <p class="muted">Select an available ticket tier to continue.</p>
              }
            </aside>
          </div>
        }
      </div>
    </section>
  `,
  styles: [`
    .back-link {
      display: inline-flex;
      align-items: center;
      gap: 0.4rem;
      margin-bottom: 1.25rem;
      font-size: 0.88rem;
      font-weight: 500;
      color: var(--text-secondary);
    }
    .back-link:hover {
      color: var(--text);
    }
    .hero-banner {
      overflow: hidden;
      margin-bottom: 2rem;
      border-color: var(--border-strong);
    }
    .banner-media {
      position: relative;
      height: clamp(220px, 32vw, 340px);
      background: var(--bg-elevated);
    }
    .banner-media img {
      width: 100%;
      height: 100%;
      object-fit: cover;
      object-position: center 25%;
      display: block;
    }
    .banner-scrim {
      position: absolute;
      inset: 0;
      background: linear-gradient(to top, rgba(17, 18, 20, 0.92) 0%, rgba(17, 18, 20, 0.25) 60%, transparent 100%);
    }
    .banner-content {
      padding: 1.5rem 2rem 1.85rem;
    }
    .banner-meta {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 1rem;
      margin-bottom: 0.55rem;
    }
    .tag-group {
      display: flex;
      gap: 0.45rem;
      flex-wrap: wrap;
    }
    .banner-content h1 {
      font-size: clamp(1.8rem, 3vw, 2.5rem);
      margin: 0 0 0.45rem;
    }
    .event-facts {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      color: var(--text-secondary);
      font-size: 0.94rem;
      margin-bottom: 0.9rem;
    }
    .desc {
      max-width: 72ch;
      margin: 0;
      color: var(--text-secondary);
    }
    .booking-layout {
      display: grid;
      grid-template-columns: 1.45fr 1fr;
      gap: 1.75rem;
      align-items: start;
    }
    .tiers-col h2 {
      margin: 0.25rem 0 1rem;
      font-size: 1.45rem;
    }
    .tier-list {
      display: flex;
      flex-direction: column;
      gap: 0.8rem;
    }
    .tier-row {
      display: flex;
      align-items: center;
      gap: 1rem;
      padding: 1.05rem 1.2rem;
      cursor: pointer;
      transition: border-color 150ms ease, background-color 150ms ease;
    }
    .tier-row:hover:not(.sold-out) {
      border-color: var(--border-strong);
      background: var(--surface-hover);
    }
    .tier-row.selected {
      border-color: var(--accent);
      background: var(--surface-hover);
    }
    .tier-row.sold-out {
      opacity: 0.5;
      cursor: not-allowed;
    }
    .tier-row input[type="radio"] {
      accent-color: var(--accent-bright);
      width: 17px;
      height: 17px;
    }
    .tier-info {
      display: flex;
      flex-direction: column;
      flex: 1;
      gap: 0.2rem;
    }
    .tier-stock {
      font-size: 0.78rem;
      color: var(--muted);
    }
    .tier-breakdown {
      display: flex;
      flex-wrap: wrap;
      gap: 0.35rem;
      font-size: 0.78rem;
      color: var(--text-secondary);
      margin-top: 0.15rem;
    }
    .held-chip {
      color: var(--warn-text);
    }
    .avail-chip {
      color: var(--text);
      font-weight: 600;
    }
    .availability-panel {
      margin: 0.85rem 0;
      padding: 0.85rem;
      border-radius: 10px;
      background: var(--bg-elevated);
      border: 1px solid var(--border);
    }
    .avail-metrics {
      display: grid;
      grid-template-columns: repeat(2, 1fr);
      gap: 0.65rem;
    }
    .metric-cell {
      display: flex;
      flex-direction: column;
      gap: 0.1rem;
    }
    .metric-label {
      font-size: 0.75rem;
      color: var(--muted);
    }
    .held-highlight {
      color: var(--warn-text);
    }
    .avail-highlight {
      color: var(--ok-text);
    }
    .avail-status-msg {
      margin: 0.65rem 0 0;
      padding-top: 0.6rem;
      border-top: 1px dashed var(--border);
      font-size: 0.83rem;
      color: var(--text-secondary);
    }
    .shortage-box {
      margin-bottom: 0.75rem;
      font-size: 0.86rem;
    }
    .shortage-actions {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      margin-top: 0.65rem;
    }
    .wait-banner {
      border-color: var(--border-strong);
      background: var(--bg-elevated);
      color: var(--text);
    }
    .tier-price {
      font-size: 1.05rem;
      font-weight: 600;
    }
    .checkout-box {
      padding: 1.6rem;
      border-color: var(--border-strong);
      position: sticky;
      top: 90px;
    }
    .checkout-box h3 {
      margin: 0.25rem 0 1.1rem;
      font-size: 1.35rem;
    }
    .summary-line,
    .summary-total {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding: 0.55rem 0;
      border-bottom: 1px dashed var(--border);
      font-size: 0.92rem;
      color: var(--text-secondary);
    }
    .summary-line strong,
    .summary-line span:last-child {
      color: var(--text);
    }
    .qty-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin: 1rem 0;
    }
    .qty-row label {
      font-size: 0.9rem;
      font-weight: 600;
      color: var(--text-secondary);
    }
    .qty-stepper {
      display: inline-flex;
      align-items: center;
      border: 1px solid var(--border-strong);
      border-radius: 8px;
      background: var(--bg-elevated);
      overflow: hidden;
    }
    .step-btn {
      width: 36px;
      height: 36px;
      border: none;
      background: transparent;
      color: var(--text);
      font-size: 1.1rem;
      cursor: pointer;
    }
    .step-btn:hover:not(:disabled) {
      background: var(--surface-hover);
    }
    .step-btn:disabled {
      opacity: 0.4;
      cursor: not-allowed;
    }
    .qty-stepper input {
      width: 52px;
      text-align: center;
      border: none;
      background: transparent;
      color: var(--text);
      font-family: var(--font-mono);
      font-size: 0.95rem;
    }
    .summary-total {
      border-bottom: none;
      border-top: 1px solid var(--border-strong);
      margin-top: 0.35rem;
      padding-top: 0.95rem;
      font-size: 1.1rem;
      color: var(--text);
    }
    .full-width {
      width: 100%;
      margin-top: 1rem;
      padding-top: 0.8rem;
      padding-bottom: 0.8rem;
    }
    .hold-note {
      font-size: 0.8rem;
      color: var(--muted);
      margin: 0.85rem 0 0;
    }
    .empty-box {
      padding: 1.5rem;
      color: var(--muted);
    }
    @media (max-width: 860px) {
      .booking-layout {
        grid-template-columns: 1fr;
      }
      .checkout-box {
        position: static;
      }
      .banner-content {
        padding: 1.25rem;
      }
    }
  `]
})
export class EventDetailsComponent implements OnInit, OnDestroy {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly location = inject(Location);
  private readonly eventService = inject(EventService);
  private readonly reservationService = inject(ReservationService);
  readonly auth = inject(AuthService);

  readonly Math = Math;
  readonly previewEvent = signal<EventSummary | null>(null);
  readonly event = signal<EventDetails | null>(null);
  readonly displayHeader = computed(() => this.event() ?? this.previewEvent());
  readonly liveVerified = signal(false);
  readonly selectedTier = signal<InventoryAvailability | null>(null);
  readonly liveTiers = signal<Record<number, InventoryAvailability>>({});
  readonly redisLive = signal<Record<number, RedisAvailability>>({});
  readonly loading = signal(true);
  readonly reserving = signal(false);
  readonly error = signal<string | null>(null);
  readonly reserveError = signal<string | null>(null);
  readonly quantityAdjustedNotice = signal<string | null>(null);
  readonly waitingForAvailability = signal(false);
  readonly waitTargetQuantity = signal(1);
  readonly waitReadyAvailable = signal(false);
  quantity = 1;
  private routeEventId = 0;
  private pendingIdempotencyKey = '';
  private waitTimer: ReturnType<typeof setInterval> | null = null;

  ngOnInit(): void {
    this.routeEventId = Number(this.route.snapshot.paramMap.get('id'));
    this.previewEvent.set(this.eventService.findPreviewEvent(this.routeEventId));
    this.loadEventDetails();
  }

  retryLoadDetails(): void {
    this.loadEventDetails();
  }

  private loadEventDetails(): void {
    const id = this.routeEventId;
    this.loading.set(true);
    this.liveVerified.set(false);
    this.error.set(null);
    this.eventService.resolveEventDetailsWithWakeup(id).subscribe({
      next: (details) => {
        if (id < 0 && details.id > 0) {
          this.routeEventId = details.id;
          this.location.replaceState(`/events/${details.id}`);
        }
        this.event.set(details);
        this.liveVerified.set(true);
        const tierMap: Record<number, InventoryAvailability> = {};
        for (const t of details.inventories) {
          tierMap[t.ticketTypeId] = t;
        }
        this.liveTiers.set(tierMap);
        const firstAvailable =
          details.inventories.find((t) => t.inStock) ??
          details.inventories.find((t) => (t.heldQuantity ?? 0) > 0) ??
          details.inventories[0] ??
          null;
        if (firstAvailable) {
          this.selectTier(firstAvailable);
        }
        this.refreshAllAvailability(details.id, details.inventories);
        this.loading.set(false);
      },
      error: (err) => {
        this.error.set(extractErrorMessage(err));
        this.loading.set(false);
      }
    });
  }

  ngOnDestroy(): void {
    this.stopWaiting();
  }

  selectTier(tier: InventoryAvailability): void {
    this.stopWaiting();
    this.selectedTier.set(tier);
    this.quantity = 1;
    this.pendingIdempotencyKey = crypto.randomUUID();
    this.reserveError.set(null);
    this.quantityAdjustedNotice.set(null);
  }

  adjustQuantity(delta: number): void {
    const tier = this.selectedTier();
    if (!tier) return;
    const max = Math.max(1, this.liveTotalFor(tier));
    this.quantity = Math.min(max, Math.max(1, this.quantity + delta));
    this.onQuantityEdited();
  }

  onQuantityEdited(): void {
    this.pendingIdempotencyKey = crypto.randomUUID();
    this.reserveError.set(null);
    this.quantityAdjustedNotice.set(null);
    if (this.waitingForAvailability() || this.waitReadyAvailable()) {
      this.stopWaiting();
    }
  }

  liveTotalFor(tier: InventoryAvailability): number {
    const t = this.liveTiers()[tier.ticketTypeId] ?? tier;
    const redis = this.redisLive()[tier.ticketTypeId];
    return redis?.mysqlTotalQuantity ?? t.totalQuantity;
  }

  liveSoldFor(tier: InventoryAvailability): number {
    const t = this.liveTiers()[tier.ticketTypeId] ?? tier;
    const redis = this.redisLive()[tier.ticketTypeId];
    if (redis) {
      return Math.max(0, redis.mysqlTotalQuantity - redis.mysqlAvailableQuantity);
    }
    return t.soldQuantity ?? 0;
  }

  liveHeldFor(tier: InventoryAvailability): number {
    const t = this.liveTiers()[tier.ticketTypeId] ?? tier;
    const redis = this.redisLive()[tier.ticketTypeId];
    if (redis) {
      return Math.max(0, redis.activeHeldQuantity);
    }
    return t.heldQuantity ?? 0;
  }

  liveAvailableFor(tier: InventoryAvailability): number {
    const t = this.liveTiers()[tier.ticketTypeId] ?? tier;
    const redis = this.redisLive()[tier.ticketTypeId];
    if (redis && redis.initializedInRedis && redis.redisAvailableQuantity !== null) {
      const mysqlEffective = Math.max(0, redis.mysqlAvailableQuantity - redis.activeHeldQuantity);
      return Math.max(0, Math.min(redis.redisAvailableQuantity, mysqlEffective));
    }
    return t.availableQuantity;
  }

  isInsufficientRequested(tier: InventoryAvailability): boolean {
    return this.quantity > this.liveAvailableFor(tier);
  }

  bookAvailableQuantity(): void {
    const tier = this.selectedTier();
    if (!tier) return;
    const avail = this.liveAvailableFor(tier);
    if (avail < 1) return;
    this.stopWaiting();
    this.quantity = avail;
    this.pendingIdempotencyKey = crypto.randomUUID();
    this.reserveError.set(null);
    const totalFormatted = (tier.price * avail).toFixed(2);
    this.quantityAdjustedNotice.set(
      `Quantity updated to ${avail} available ${avail === 1 ? 'ticket' : 'tickets'} (Total: ₹${totalFormatted}). Click Reserve below to lock seats.`
    );
  }

  startWaitingForTickets(): void {
    const ev = this.event();
    const tier = this.selectedTier();
    if (!ev || !tier) return;
    this.stopWaiting();
    const target = Math.max(1, this.quantity);
    this.waitTargetQuantity.set(target);
    this.waitReadyAvailable.set(false);
    this.waitingForAvailability.set(true);
    this.reserveError.set(null);
    this.quantityAdjustedNotice.set(null);

    this.refreshTierAndCheckWait(ev.id, tier.ticketTypeId);
    this.waitTimer = setInterval(() => {
      const currentEv = this.event();
      const currentTier = this.selectedTier();
      if (!currentEv || !currentTier || !this.waitingForAvailability()) {
        return;
      }
      this.refreshTierAndCheckWait(currentEv.id, currentTier.ticketTypeId);
    }, 5000);
  }

  stopWaiting(): void {
    if (this.waitTimer) {
      clearInterval(this.waitTimer);
      this.waitTimer = null;
    }
    this.waitingForAvailability.set(false);
    this.waitReadyAvailable.set(false);
  }

  retryAfterWait(): void {
    const target = this.waitTargetQuantity();
    this.stopWaiting();
    this.quantity = target;
    this.pendingIdempotencyKey = crypto.randomUUID();
    this.reserveTickets();
  }

  totalLiveAvailable(ev: EventDetails): number {
    if (!ev.inventories || ev.inventories.length === 0) {
      return ev.availableTickets;
    }
    return ev.inventories.reduce((sum, tier) => sum + Math.max(0, this.liveAvailableFor(tier)), 0);
  }

  posterUrl(ev: Pick<EventSummary, 'name' | 'category' | 'bannerUrl'>): string {
    return resolveEventPoster(ev.name, ev.category, ev.bannerUrl);
  }

  categoryLabel(ev: Pick<EventSummary, 'name' | 'category'>): string {
    return displayCategory(ev);
  }

  onPosterError(event: Event, ev: Pick<EventSummary, 'name' | 'category'>): void {
    const img = event.target as HTMLImageElement;
    if (img.dataset['fallbackApplied'] === '2') {
      return;
    }
    if (img.dataset['fallbackApplied'] !== '1') {
      const localFallback = resolveLocalCatalogImage(ev.name, ev.category);
      if (localFallback && !img.src.endsWith(localFallback)) {
        img.dataset['fallbackApplied'] = '1';
        img.src = localFallback;
        return;
      }
    }
    img.dataset['fallbackApplied'] = '2';
    img.src = fallbackPosterPlaceholder();
  }

  reserveTickets(): void {
    const ev = this.event();
    const tier = this.selectedTier();
    const user = this.auth.currentUser();
    if (this.reserving() || !this.liveVerified() || !ev || !tier || !user) return;

    if (!Number.isInteger(this.quantity) || this.quantity < 1) {
      this.reserveError.set('Please choose at least 1 ticket.');
      return;
    }

    if (!this.pendingIdempotencyKey) {
      this.pendingIdempotencyKey = crypto.randomUUID();
    }

    this.reserving.set(true);
    this.reserveError.set(null);

    forkJoin({
      tiers: this.eventService.getEventAvailability(ev.id),
      redis: this.reservationService.getRedisAvailability(ev.id, tier.ticketTypeId).pipe(
        catchError(() => of(null))
      )
    })
      .pipe(
        switchMap(({ tiers, redis }) => {
          const map: Record<number, InventoryAvailability> = {};
          for (const item of tiers) {
            map[item.ticketTypeId] = item;
          }
          this.liveTiers.set(map);
          if (redis) {
            this.redisLive.update((curr) => ({ ...curr, [tier.ticketTypeId]: redis }));
          }

          if (this.liveAvailableFor(tier) < this.quantity) {
            return of(null);
          }

          return this.reservationService.reserve(
            {
              userId: user.id,
              eventId: ev.id,
              ticketTypeId: tier.ticketTypeId,
              quantity: this.quantity
            },
            this.pendingIdempotencyKey
          );
        })
      )
      .subscribe({
        next: (res) => {
          this.reserving.set(false);
          if (!res) {
            this.quantityAdjustedNotice.set(null);
            this.pendingIdempotencyKey = crypto.randomUUID();
            return;
          }
          this.eventService.invalidateCache();
          this.router.navigate(['/checkout', res.reservationId]);
        },
        error: (err) => {
          this.reserving.set(false);
          const msg = extractErrorMessage(err);
          const isInsufficientErr =
            err?.status === 409 && msg.toLowerCase().includes('insufficient tickets');
          this.reserveError.set(isInsufficientErr ? null : msg);
          this.quantityAdjustedNotice.set(null);
          this.pendingIdempotencyKey = crypto.randomUUID();
          this.refreshAllAvailability(ev.id, ev.inventories);
        }
      });
  }

  private refreshAllAvailability(eventId: number, inventories: InventoryAvailability[]): void {
    this.eventService.getEventAvailability(eventId).subscribe({
      next: (list) => {
        const map: Record<number, InventoryAvailability> = {};
        for (const item of list) {
          map[item.ticketTypeId] = item;
        }
        this.liveTiers.set(map);
      },
      error: () => {}
    });
    for (const tier of inventories) {
      this.fetchRedisAvailability(eventId, tier.ticketTypeId);
    }
  }

  private refreshTierAndCheckWait(eventId: number, ticketTypeId: number): void {
    this.eventService.getEventAvailability(eventId).subscribe({
      next: (list) => {
        const map: Record<number, InventoryAvailability> = {};
        for (const item of list) {
          map[item.ticketTypeId] = item;
        }
        this.liveTiers.set(map);
        this.reservationService.getRedisAvailability(eventId, ticketTypeId).subscribe({
          next: (avail) => {
            this.redisLive.update((curr) => ({ ...curr, [ticketTypeId]: avail }));
            const tier = this.selectedTier();
            if (tier && this.waitingForAvailability() && this.liveAvailableFor(tier) >= this.waitTargetQuantity()) {
              if (this.waitTimer) {
                clearInterval(this.waitTimer);
                this.waitTimer = null;
              }
              this.waitingForAvailability.set(false);
              this.waitReadyAvailable.set(true);
            }
          },
          error: () => {}
        });
      },
      error: () => {}
    });
  }

  private fetchRedisAvailability(eventId: number, ticketTypeId: number): void {
    this.reservationService.getRedisAvailability(eventId, ticketTypeId).subscribe({
      next: (avail) => {
        this.redisLive.update((curr) => ({ ...curr, [ticketTypeId]: avail }));
      },
      error: () => {
        // Fallback to database inventory count if Redis availability has not been initialized yet
      }
    });
  }
}

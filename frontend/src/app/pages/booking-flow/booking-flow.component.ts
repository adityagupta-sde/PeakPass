import { Component, NgZone, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { CurrencyPipe, DatePipe } from '@angular/common';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { EventService } from '../../core/services/event.service';
import { PaymentService, RazorpaySuccessPayload } from '../../core/services/payment.service';
import { ReservationService } from '../../core/services/reservation.service';
import {
  EventDetails,
  PaymentOrderResponse,
  PaymentStatusResponse,
  PaymentVerificationResponse,
  ReservationResponse
} from '../../core/models/peakpass.models';
import { StatusBadgeComponent } from '../../shared/components/status-badge.component';
import { extractErrorMessage } from '../../core/utils/error.util';
import {
  CheckoutPlatform,
  buildRazorpayDisplayConfig,
  detectCheckoutPlatform,
  isRazorpayTestKey
} from '../../core/utils/razorpay-checkout.util';

@Component({
  selector: 'app-booking-flow',
  standalone: true,
  imports: [RouterLink, CurrencyPipe, DatePipe, StatusBadgeComponent],
  template: `
    <section class="page-shell">
      <div class="container">
        <a routerLink="/events" class="back-link">← Back to Explore Events</a>

        @if (loading()) {
          <div class="skeleton-card" style="height: 260px;">
            <div class="skeleton-block" style="height: 100%;"></div>
          </div>
        } @else if (error()) {
          <div class="alert alert-error">{{ error() }}</div>
        } @else if (reservation(); as res) {
          <div class="checkout-grid">
            <div class="card main-panel">
              <div class="panel-head">
                <div>
                  <span class="eyebrow">Ticket Hold &amp; Payment</span>
                  <h1 class="mono" style="font-size: 1.4rem; margin: 0.3rem 0 0;">{{ res.reservationId }}</h1>
                </div>
                <app-status-badge [status]="res.status" />
              </div>

              <hr class="divider" />

              @if (eventDetails(); as ev) {
                <div class="event-summary">
                  <h2>{{ ev.name }}</h2>
                  <p class="muted">{{ ev.venue }} · {{ ev.eventDate | date: 'EEEE, MMM d, y · HH:mm' }}</p>
                </div>
              }

              <div class="ledger-rows">
                <div class="ledger-row">
                  <span>Quantity</span>
                  <strong class="mono">{{ res.quantity }} ticket(s)</strong>
                </div>
                <div class="ledger-row">
                  <span>Unit Price</span>
                  <span class="mono">{{ res.unitPrice | currency: 'INR' : 'symbol' : '1.2-2' }}</span>
                </div>
                <div class="ledger-row">
                  <span>Hold Expires At</span>
                  <span class="mono">{{ res.expiresAt | date: 'medium' }}</span>
                </div>
                @if (latestPayment(); as pay) {
                  <div class="ledger-row">
                    <span>Latest Payment Attempt</span>
                    <app-status-badge [status]="pay.status" />
                  </div>
                }
                <div class="ledger-row total">
                  <span>Total Payable</span>
                  <strong class="mono">{{ res.totalAmount | currency: 'INR' : 'symbol' : '1.2-2' }}</strong>
                </div>
              </div>

              @if (paymentMessage()) {
                <div class="alert" [class.alert-error]="paymentFailed()" [class.alert-success]="!paymentFailed()">
                  {{ paymentMessage() }}
                </div>
              } @else if (latestPayment(); as pay) {
                @if (pay.status === 'AUTHORIZED') {
                  <div class="alert">
                    Payment is authorized and awaiting final confirmation from Razorpay. Use Refresh Status if it does not redirect automatically.
                  </div>
                } @else if (pay.status === 'FAILED' && pay.failureReason) {
                  <div class="alert alert-error">
                    Previous payment attempt failed: {{ pay.failureReason }}. You can retry while your hold is active.
                  </div>
                } @else if (pay.status === 'REFUNDED' || pay.status === 'REFUND_REQUIRED') {
                  <div class="alert alert-error">
                    Payment status: {{ pay.status }}. {{ pay.failureReason || 'Your payment could not be applied to this reservation.' }}
                  </div>
                }
              }

              @if (res.status === 'CONFIRMED' && res.bookingId) {
                <div class="alert alert-success">
                  Reservation confirmed! Booking reference: <strong class="mono">{{ res.bookingReference }}</strong>
                </div>
                <a [routerLink]="['/bookings', res.bookingId, 'confirmation']" class="btn btn-primary">
                  View Ticket Confirmation
                </a>
              } @else if (res.status === 'HELD') {
                <div class="actions">
                  <button
                    type="button"
                    class="btn btn-primary"
                    [disabled]="processing() || remainingSeconds() <= 0"
                    (click)="startRazorpayPayment()">
                    {{ processing() ? 'Processing Payment…' : 'Proceed to Payment' }}
                  </button>
                  @if (latestPayment()) {
                    <button
                      type="button"
                      class="btn"
                      [disabled]="processing() || checkingStatus()"
                      (click)="refreshStatus(res.reservationId)">
                      {{ checkingStatus() ? 'Checking…' : 'Refresh Payment Status' }}
                    </button>
                  }
                  <button
                    type="button"
                    class="btn btn-danger"
                    [disabled]="processing()"
                    (click)="cancelHold()">
                    Release Hold
                  </button>
                </div>
              } @else {
                <div class="alert alert-error">
                  This reservation is {{ res.status }} and can no longer be completed.
                </div>
                <a [routerLink]="['/events', res.eventId]" class="btn">Return to Event</a>
              }
            </div>

            <aside class="card timer-panel">
              <span class="eyebrow">Hold Time Remaining</span>
              <div class="countdown mono" [class.urgent]="remainingSeconds() <= 60">
                {{ formattedCountdown() }}
              </div>
              <p class="muted" style="font-size: 0.85rem; margin: 0;">
                Synchronized with server expiration at
                <span class="mono">{{ res.expiresAt | date: 'HH:mm:ss' }}</span>.
              </p>
              <hr class="divider" />
              <p class="eyebrow">Supported Payment Methods</p>
              <p class="muted" style="font-size: 0.84rem; margin: 0.4rem 0 0;">
                @if (checkoutPlatform() === 'mobile') {
                  Mobile checkout opens supported UPI Intent apps (Google Pay, PhonePe, Paytm, and other installed UPI apps), alongside Cards, Netbanking, Wallets, and Pay Later. Bookings confirm only after server-side signature verification.
                } @else {
                  Desktop checkout uses Razorpay UPI (QR Code, plus Test Mode VPA where enabled by Razorpay) alongside Cards, Netbanking, Wallets, and Pay Later. Bookings confirm only after server-side signature verification.
                }
              </p>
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
      margin-bottom: 1.2rem;
      font-size: 0.88rem;
      color: var(--text-secondary);
    }
    .back-link:hover { color: var(--text); }
    .checkout-grid {
      display: grid;
      grid-template-columns: 1.55fr 1fr;
      gap: 1.75rem;
      align-items: start;
    }
    .main-panel, .timer-panel { padding: 1.75rem; }
    .panel-head {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 1rem;
      flex-wrap: wrap;
    }
    .event-summary h2 { margin-bottom: 0.25rem; }
    .ledger-rows { margin: 1.25rem 0; }
    .ledger-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding: 0.6rem 0;
      border-bottom: 1px dashed var(--border);
      font-size: 0.92rem;
      color: var(--text-secondary);
    }
    .ledger-row strong, .ledger-row span:last-child { color: var(--text); }
    .ledger-row.total {
      border-bottom: none;
      border-top: 1px solid var(--border-strong);
      margin-top: 0.35rem;
      padding-top: 0.9rem;
      font-size: 1.1rem;
      color: var(--text);
    }
    .actions { display: flex; gap: 0.75rem; flex-wrap: wrap; margin-top: 1rem; }
    .countdown {
      font-size: 2.85rem;
      font-weight: 600;
      letter-spacing: 0.04em;
      margin: 0.75rem 0 0.5rem;
      color: var(--text);
    }
    .countdown.urgent { color: var(--danger); }
    @media (max-width: 820px) {
      .checkout-grid { grid-template-columns: 1fr; }
    }
  `]
})
export class BookingFlowComponent implements OnInit, OnDestroy {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly zone = inject(NgZone);
  private readonly auth = inject(AuthService);
  private readonly eventService = inject(EventService);
  private readonly reservationService = inject(ReservationService);
  private readonly paymentService = inject(PaymentService);

  readonly reservation = signal<ReservationResponse | null>(null);
  readonly eventDetails = signal<EventDetails | null>(null);
  readonly latestPayment = signal<PaymentStatusResponse | null>(null);
  readonly loading = signal(true);
  readonly processing = signal(false);
  readonly checkingStatus = signal(false);
  readonly error = signal<string | null>(null);
  readonly paymentMessage = signal<string | null>(null);
  readonly paymentFailed = signal(false);
  readonly remainingSeconds = signal(0);
  readonly checkoutPlatform = signal<CheckoutPlatform>(detectCheckoutPlatform());

  private timerId: ReturnType<typeof setInterval> | null = null;
  private orderIdempotencyKey = '';

  ngOnInit(): void {
    const reservationId = this.route.snapshot.paramMap.get('reservationId') ?? '';
    this.orderIdempotencyKey = `pay-${reservationId}`;
    this.loadReservation(reservationId);
  }

  ngOnDestroy(): void {
    this.stopTimer();
  }

  formattedCountdown(): string {
    const secs = this.remainingSeconds();
    const m = Math.floor(secs / 60).toString().padStart(2, '0');
    const s = (secs % 60).toString().padStart(2, '0');
    return `${m}:${s}`;
  }

  startRazorpayPayment(): void {
    const res = this.reservation();
    const user = this.auth.currentUser();
    if (!res || !user) return;

    if (this.latestPayment()?.status === 'FAILED') {
      this.orderIdempotencyKey = `pay-${res.reservationId}-${crypto.randomUUID().slice(0, 8)}`;
    }

    this.processing.set(true);
    this.paymentMessage.set(null);
    this.paymentFailed.set(false);

    this.paymentService.createOrder(res.reservationId, user.id, this.orderIdempotencyKey).subscribe({
      next: (order) => this.openCheckout(order, res),
      error: (err) => {
        this.processing.set(false);
        this.paymentFailed.set(true);
        this.paymentMessage.set(extractErrorMessage(err));
        this.loadReservation(res.reservationId);
      }
    });
  }

  refreshStatus(reservationId: string): void {
    this.checkingStatus.set(true);
    this.loadReservation(reservationId, true);
  }

  cancelHold(): void {
    const res = this.reservation();
    const user = this.auth.currentUser();
    if (!res || !user) return;

    this.processing.set(true);
    this.reservationService.cancelReservation(res.reservationId, user.id).subscribe({
      next: (updated) => {
        this.processing.set(false);
        this.reservation.set(updated);
        this.stopTimer();
      },
      error: (err) => {
        this.processing.set(false);
        this.paymentFailed.set(true);
        this.paymentMessage.set(extractErrorMessage(err));
      }
    });
  }

  private openCheckout(order: PaymentOrderResponse, res: ReservationResponse): void {
    const user = this.auth.currentUser();
    if (!this.paymentService.isCheckoutScriptAvailable() || !window.Razorpay) {
      this.processing.set(false);
      this.paymentFailed.set(true);
      this.paymentMessage.set('Checkout script failed to load. Please refresh and try again.');
      return;
    }

    const platform = detectCheckoutPlatform();
    this.checkoutPlatform.set(platform);

    const options: Record<string, unknown> = {
      key: order.razorpayKeyId,
      amount: Math.round(order.amount * 100),
      currency: order.currency,
      name: 'PeakPass',
      description: `Reservation ${res.reservationId}`,
      order_id: order.razorpayOrderId,
      prefill: {
        name: user?.fullName ?? '',
        email: user?.email ?? '',
        contact: user?.phone ?? ''
      },
      config: {
        display: buildRazorpayDisplayConfig(platform, isRazorpayTestKey(order.razorpayKeyId))
      },
      theme: { color: '#7C3AED' },
      modal: {
        ondismiss: () => {
          this.zone.run(() => {
            this.processing.set(false);
            this.paymentMessage.set(
              'Checkout closed. If you initiated a UPI payment, status will refresh automatically while your hold remains active.'
            );
            this.paymentFailed.set(false);
            this.refreshStatus(res.reservationId);
          });
        }
      },
      handler: (payload: RazorpaySuccessPayload) => {
        this.zone.run(() => this.verifyOnServer(payload, res.reservationId));
      }
    };

    const rzp = new window.Razorpay(options);
    rzp.on('payment.failed', (failureResp: unknown) => {
      this.zone.run(() => {
        this.processing.set(false);
        this.paymentFailed.set(true);
        this.orderIdempotencyKey = `pay-${res.reservationId}-${crypto.randomUUID().slice(0, 8)}`;
        const reason = this.extractRazorpayFailureDescription(failureResp);
        this.paymentMessage.set(
          reason
            ? `Payment failed: ${reason}. You may retry while the hold is active.`
            : 'Payment failed during checkout. You may retry while the hold is active.'
        );
        this.refreshStatus(res.reservationId);
      });
    });
    rzp.open();
  }

  private verifyOnServer(payload: RazorpaySuccessPayload, reservationId: string): void {
    const user = this.auth.currentUser();
    if (!user) return;

    this.paymentMessage.set('Verifying payment confirmation with PeakPass…');
    this.paymentFailed.set(false);

    this.paymentService
      .verifyPayment({
        userId: user.id,
        razorpayOrderId: payload.razorpay_order_id,
        razorpayPaymentId: payload.razorpay_payment_id,
        razorpaySignature: payload.razorpay_signature
      })
      .subscribe({
        next: (res: PaymentVerificationResponse) => {
          this.processing.set(false);
          if (res.bookingConfirmed && res.booking) {
            this.stopTimer();
            this.router.navigate(['/bookings', res.booking.id, 'confirmation']);
          } else {
            this.paymentFailed.set(true);
            this.paymentMessage.set(res.message);
            this.loadReservation(reservationId);
          }
        },
        error: (err) => {
          this.processing.set(false);
          this.paymentFailed.set(true);
          this.paymentMessage.set(extractErrorMessage(err));
          this.loadReservation(reservationId);
        }
      });
  }

  private loadReservation(reservationId: string, redirectIfConfirmed = false): void {
    const userId = this.auth.currentUser()?.id;
    this.reservationService.getReservation(reservationId, userId).subscribe({
      next: (res) => {
        this.reservation.set(res);
        this.loading.set(false);
        this.checkingStatus.set(false);
        this.syncCountdown(res);
        if (redirectIfConfirmed && res.status === 'CONFIRMED' && res.bookingId) {
          this.stopTimer();
          this.router.navigate(['/bookings', res.bookingId, 'confirmation']);
          return;
        }
        if (!this.eventDetails()) {
          this.eventService.getEventDetails(res.eventId).subscribe({
            next: (ev) => this.eventDetails.set(ev)
          });
        }
        this.loadLatestPayment(reservationId, userId);
      },
      error: (err) => {
        this.error.set(extractErrorMessage(err));
        this.loading.set(false);
        this.checkingStatus.set(false);
      }
    });
  }

  private loadLatestPayment(reservationId: string, userId?: number): void {
    this.paymentService.getPaymentsByReservation(reservationId, userId).subscribe({
      next: (list) => {
        this.latestPayment.set(list[0] ?? null);
      },
      error: () => {
        // Ignore silent status lookup failure so reservation view stays usable
      }
    });
  }

  private extractRazorpayFailureDescription(resp: unknown): string | null {
    if (!resp || typeof resp !== 'object') return null;
    const err = (resp as { error?: { description?: unknown } }).error;
    return err && typeof err.description === 'string' && err.description.trim()
      ? err.description.trim()
      : null;
  }

  private syncCountdown(res: ReservationResponse): void {
    this.stopTimer();
    if (res.status !== 'HELD') {
      this.remainingSeconds.set(0);
      return;
    }

    const updateRemaining = () => {
      const diff = Math.floor((new Date(res.expiresAt).getTime() - Date.now()) / 1000);
      this.remainingSeconds.set(Math.max(0, diff));
      if (diff <= 0) {
        this.stopTimer();
        this.loadReservation(res.reservationId);
      }
    };

    updateRemaining();
    this.timerId = setInterval(updateRemaining, 1000);
  }

  private stopTimer(): void {
    if (this.timerId !== null) {
      clearInterval(this.timerId);
      this.timerId = null;
    }
  }
}

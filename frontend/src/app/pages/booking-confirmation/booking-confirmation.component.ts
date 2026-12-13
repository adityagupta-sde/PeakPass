import { Component, OnInit, inject, signal } from '@angular/core';
import { CurrencyPipe, DatePipe } from '@angular/common';
import { ActivatedRoute, RouterLink } from '@angular/router';
import QRCode from 'qrcode';
import { BookingService } from '../../core/services/booking.service';
import { BookingResponse } from '../../core/models/peakpass.models';
import { StatusBadgeComponent } from '../../shared/components/status-badge.component';
import { LogoComponent } from '../../shared/components/logo.component';
import { resolveEventPoster } from '../../core/data/event-catalog.util';
import { extractErrorMessage } from '../../core/utils/error.util';

@Component({
  selector: 'app-booking-confirmation',
  standalone: true,
  imports: [RouterLink, CurrencyPipe, DatePipe, StatusBadgeComponent, LogoComponent],
  template: `
    <section class="page-shell">
      <div class="container stub-wrap">
        @if (loading()) {
          <div class="skeleton-card" style="height: 360px;">
            <div class="skeleton-block" style="height: 100%;"></div>
          </div>
        } @else if (error()) {
          <div class="alert alert-error">{{ error() }}</div>
        } @else if (booking(); as b) {
          <div class="card ticket-stub">
            <div class="stub-banner">
              <img
                [src]="posterFor(b)"
                [alt]="b.eventName"
                (error)="onPosterError($event)" />
              <div class="banner-scrim"></div>
              <div class="banner-overlay">
                <span class="eyebrow">Official Event Pass</span>
                <h2>{{ b.eventName }}</h2>
                <p class="venue-line">
                  {{ b.venue }}@if (b.eventCity) {, {{ b.eventCity }}} · {{ b.eventDate | date: 'EEEE, MMMM d, y · HH:mm' }}
                </p>
              </div>
            </div>

            <div class="stub-content">
              <div class="stub-top">
                <div>
                  <span class="eyebrow">Booking ID</span>
                  <h1 class="mono ref-heading">{{ b.bookingReference }}</h1>
                  <p class="muted" style="margin: 0.35rem 0 0; font-size: 0.92rem;">
                    Ticket Holder: <strong style="color: var(--text);">{{ b.userFullName }}</strong>
                  </p>
                </div>
                <div class="status-group">
                  <app-status-badge [status]="b.status" />
                  @if (b.status === 'CONFIRMED') {
                    <span class="entry-pill" [class.used]="b.entryUsed" [class.valid]="!b.entryUsed">
                      {{ b.entryUsed ? 'ENTRY USED' : 'VALID TICKET' }}
                    </span>
                  }
                </div>
              </div>

              @if (b.status === 'CANCELLED') {
                <div class="alert alert-error" style="margin-top: 1rem;">
                  <strong>Ticket Cancelled</strong>
                  @if (b.refundMessage) {
                    <div style="margin-top: 0.3rem;">{{ b.refundMessage }}</div>
                  }
                  @if (b.refundStatus && b.refundStatus !== 'NONE') {
                    <div class="mono" style="margin-top: 0.35rem; font-size: 0.8rem;">
                      Refund Status: {{ b.refundStatus }}
                      @if (b.razorpayRefundId) { · Refund ID: {{ b.razorpayRefundId }} }
                    </div>
                  }
                </div>
              }

              <hr class="divider" />

              <div class="ticket-main-split">
                <div class="details-pane">
                  <div class="stub-grid">
                    <div>
                      <span class="eyebrow">Ticket Holder</span>
                      <p><strong>{{ b.userFullName }}</strong></p>
                    </div>
                    <div>
                      <span class="eyebrow">Event</span>
                      <p><strong>{{ b.eventName }}</strong></p>
                    </div>
                    <div>
                      <span class="eyebrow">Venue</span>
                      <p>{{ b.venue }}@if (b.eventCity) {, {{ b.eventCity }}}</p>
                    </div>
                    <div>
                      <span class="eyebrow">Date &amp; Time</span>
                      <p class="mono">{{ b.eventDate | date: 'MMM d, y · HH:mm' }}</p>
                    </div>
                    <div>
                      <span class="eyebrow">Ticket Type</span>
                      <p><strong>{{ b.ticketTypeName }}</strong></p>
                    </div>
                    <div>
                      <span class="eyebrow">Quantity</span>
                      <p class="mono"><strong>{{ b.quantity }} ticket(s)</strong></p>
                    </div>
                    <div>
                      <span class="eyebrow">Amount Paid</span>
                      <p class="mono amount-highlight">{{ b.totalAmount | currency: 'INR' : 'symbol' : '1.2-2' }}</p>
                    </div>
                    <div>
                      <span class="eyebrow">Booked On</span>
                      <p class="mono">{{ b.createdAt | date: 'medium' }}</p>
                    </div>
                    <div>
                      <span class="eyebrow">Entry Status</span>
                      <p class="mono" [class.text-valid]="b.status === 'CONFIRMED' && !b.entryUsed" [class.text-used]="b.entryUsed">
                        @if (b.status !== 'CONFIRMED') {
                          NOT VALID ({{ b.status }})
                        } @else if (b.entryUsed) {
                          ENTRY USED @if (b.entryUsedAt) { · {{ b.entryUsedAt | date: 'short' }} }
                        } @else {
                          VALID TICKET
                        }
                      </p>
                    </div>
                  </div>
                </div>

                <div class="qr-pane">
                  @if (b.status === 'CONFIRMED' && b.ticketVerificationToken) {
                    <div class="qr-card" [class.qr-used]="b.entryUsed">
                      <span class="scan-label">SCAN FOR ENTRY</span>
                      @if (qrDataUrl()) {
                        <div class="qr-frame">
                          <img [src]="qrDataUrl()!" [alt]="'Entry QR code for ' + b.bookingReference" />
                        </div>
                      } @else {
                        <div class="qr-loading muted">Generating QR…</div>
                      }
                      <span class="entry-status-tag" [class.used]="b.entryUsed" [class.valid]="!b.entryUsed">
                        {{ b.entryUsed ? 'ENTRY USED' : 'VALID TICKET' }}
                      </span>
                      @if (b.entryCode) {
                        <div class="entry-code-box">
                          <span class="entry-code-label">ENTRY CODE</span>
                          <strong class="mono entry-code-val">{{ formatEntryCode(b.entryCode) }}</strong>
                          <button type="button" class="copy-mini-btn" (click)="copyCode(b.entryCode)">
                            {{ copiedCode() ? 'Copied' : 'Copy' }}
                          </button>
                        </div>
                      }
                      <span class="qr-hint mono">Use QR scan or Entry Code at gate</span>
                    </div>
                  } @else {
                    <div class="qr-card qr-invalid">
                      <span class="scan-label">ENTRY PASS INACTIVE</span>
                      <p class="muted" style="font-size: 0.82rem; margin: 0.5rem 0 0;">
                        Only active confirmed bookings hold a valid entry QR code.
                      </p>
                    </div>
                  }
                </div>
              </div>

              @if (pdfError()) {
                <div class="alert alert-error" style="margin-top: 1rem;">{{ pdfError() }}</div>
              }

              <hr class="divider" />

              <div class="stub-actions">
                <button
                  type="button"
                  class="btn btn-primary"
                  [disabled]="downloadingPdf()"
                  (click)="downloadPdf(b)">
                  {{ downloadingPdf() ? 'Generating PDF…' : 'Download Ticket as PDF' }}
                </button>
                <a routerLink="/my-bookings" class="btn">Go to My Bookings</a>
                <a routerLink="/events" class="btn">Explore More Events</a>
              </div>

              <div class="ticket-footer">
                <app-logo />
                <span class="muted footer-note">
                  Single-use verified digital pass · Present QR at venue gate
                </span>
              </div>
            </div>
          </div>
        }
      </div>
    </section>
  `,
  styles: [`
    .stub-wrap { max-width: 860px; }
    .ticket-stub {
      overflow: hidden;
      border: 1px solid rgba(139, 92, 246, 0.36);
      background: linear-gradient(180deg, rgba(24, 18, 42, 0.96) 0%, #12121b 100%);
      box-shadow: 0 22px 48px rgba(0, 0, 0, 0.45);
    }
    .stub-banner {
      position: relative;
      height: 250px;
      border-bottom: 1px solid var(--border);
      background: #171426;
      overflow: hidden;
    }
    .stub-banner img {
      width: 100%;
      height: 100%;
      object-fit: cover;
      object-position: center 30%;
      display: block;
    }
    .banner-scrim {
      position: absolute;
      inset: 0;
      background: linear-gradient(180deg, rgba(12, 10, 22, 0.16) 0%, rgba(14, 12, 26, 0.88) 100%);
    }
    .banner-overlay {
      position: absolute;
      left: 2rem;
      right: 2rem;
      bottom: 1.35rem;
    }
    .banner-overlay h2 {
      margin: 0.25rem 0 0.2rem;
      font-size: clamp(1.45rem, 2.6vw, 2rem);
      color: #ffffff;
    }
    .venue-line {
      margin: 0;
      color: #ddd6fe;
      font-size: 0.92rem;
    }
    .stub-content {
      padding: 1.85rem 2rem;
    }
    .stub-top {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 1rem;
      flex-wrap: wrap;
    }
    .ref-heading {
      font-size: 1.45rem;
      margin: 0.25rem 0 0;
      color: #f5f3ff;
    }
    .status-group {
      display: flex;
      align-items: center;
      gap: 0.55rem;
      flex-wrap: wrap;
    }
    .entry-pill, .entry-status-tag {
      display: inline-flex;
      align-items: center;
      padding: 0.24rem 0.65rem;
      border-radius: 999px;
      font-family: var(--font-mono);
      font-size: 0.72rem;
      font-weight: 700;
      letter-spacing: 0.05em;
    }
    .entry-pill.valid, .entry-status-tag.valid {
      background: rgba(16, 185, 129, 0.16);
      border: 1px solid rgba(52, 211, 153, 0.45);
      color: #6ee7b7;
    }
    .entry-pill.used, .entry-status-tag.used {
      background: rgba(245, 158, 11, 0.16);
      border: 1px solid rgba(251, 191, 36, 0.42);
      color: #fcd34d;
    }
    .ticket-main-split {
      display: grid;
      grid-template-columns: 1.55fr 240px;
      gap: 1.75rem;
      align-items: center;
      margin: 1.25rem 0;
    }
    .stub-grid {
      display: grid;
      grid-template-columns: repeat(2, 1fr);
      gap: 1.15rem 1.35rem;
    }
    .stub-grid p { margin: 0.3rem 0 0; }
    .amount-highlight {
      color: #c4b5fd;
      font-weight: 700;
      font-size: 1.08rem;
    }
    .text-valid { color: #6ee7b7; font-weight: 600; }
    .text-used { color: #fcd34d; font-weight: 600; }
    .qr-card {
      display: flex;
      flex-direction: column;
      align-items: center;
      text-align: center;
      gap: 0.65rem;
      padding: 1.1rem;
      border-radius: 14px;
      background: rgba(139, 92, 246, 0.1);
      border: 1px solid rgba(167, 139, 250, 0.35);
    }
    .qr-card.qr-used {
      opacity: 0.78;
      border-color: rgba(251, 191, 36, 0.35);
    }
    .qr-card.qr-invalid {
      background: rgba(239, 68, 68, 0.08);
      border-color: rgba(248, 113, 113, 0.35);
    }
    .scan-label {
      font-family: var(--font-mono);
      font-size: 0.72rem;
      font-weight: 700;
      letter-spacing: 0.14em;
      color: #ddd6fe;
    }
    .qr-frame {
      background: #ffffff;
      padding: 0.6rem;
      border-radius: 10px;
      width: 176px;
      height: 176px;
      display: flex;
      align-items: center;
      justify-content: center;
    }
    .qr-frame img {
      width: 100%;
      height: 100%;
      display: block;
    }
    .qr-loading {
      width: 176px;
      height: 176px;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 0.82rem;
    }
    .qr-hint {
      font-size: 0.7rem;
      color: var(--muted);
    }
    .entry-code-box {
      width: 100%;
      padding: 0.45rem 0.6rem;
      border-radius: 8px;
      background: rgba(15, 13, 28, 0.75);
      border: 1px solid rgba(167, 139, 250, 0.28);
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 0.2rem;
    }
    .entry-code-label {
      font-size: 0.65rem;
      letter-spacing: 0.12em;
      color: #a78bfa;
      font-family: var(--font-mono);
    }
    .entry-code-val {
      font-size: 0.96rem;
      letter-spacing: 0.08em;
      color: #ffffff;
    }
    .copy-mini-btn {
      margin-top: 0.15rem;
      padding: 0.18rem 0.55rem;
      border-radius: 6px;
      border: 1px solid rgba(167, 139, 250, 0.35);
      background: rgba(139, 92, 246, 0.16);
      color: #ddd6fe;
      font-size: 0.7rem;
      cursor: pointer;
    }
    .stub-actions {
      display: flex;
      gap: 0.75rem;
      flex-wrap: wrap;
    }
    .ticket-footer {
      margin-top: 1.5rem;
      padding-top: 1.1rem;
      border-top: 1px dashed rgba(167, 139, 250, 0.25);
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 1rem;
      flex-wrap: wrap;
    }
    .footer-note { font-size: 0.8rem; }
    @media (max-width: 740px) {
      .stub-banner { height: 210px; }
      .banner-overlay { left: 1.25rem; right: 1.25rem; bottom: 1rem; }
      .stub-content { padding: 1.35rem; }
      .ticket-main-split { grid-template-columns: 1fr; }
      .stub-grid { grid-template-columns: 1fr 1fr; }
    }
    @media (max-width: 480px) {
      .stub-grid { grid-template-columns: 1fr; }
    }
  `]
})
export class BookingConfirmationComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly bookingService = inject(BookingService);

  readonly booking = signal<BookingResponse | null>(null);
  readonly qrDataUrl = signal<string | null>(null);
  readonly loading = signal(true);
  readonly downloadingPdf = signal(false);
  readonly copiedCode = signal(false);
  readonly error = signal<string | null>(null);
  readonly pdfError = signal<string | null>(null);

  ngOnInit(): void {
    const id = Number(this.route.snapshot.paramMap.get('bookingId'));
    this.bookingService.getBookingById(id).subscribe({
      next: (data) => {
        this.booking.set(data);
        this.loading.set(false);
        this.generateQr(data);
      },
      error: (err) => {
        this.error.set(extractErrorMessage(err));
        this.loading.set(false);
      }
    });
  }

  posterFor(booking: BookingResponse): string {
    return resolveEventPoster(booking.eventName, null, booking.eventBannerUrl);
  }

  onPosterError(event: Event): void {
    const img = event.target as HTMLImageElement | null;
    if (!img) return;
    const fallback = resolveEventPoster('', null, null);
    if (img.src !== fallback) {
      img.src = fallback;
    }
  }

  formatEntryCode(code: string | null | undefined): string {
    if (!code) return '';
    return code.length === 8 ? `${code.slice(0, 4)}-${code.slice(4)}` : code;
  }

  copyCode(code: string): void {
    navigator.clipboard?.writeText(this.formatEntryCode(code)).then(() => {
      this.copiedCode.set(true);
      setTimeout(() => this.copiedCode.set(false), 2000);
    }).catch(() => {});
  }

  async downloadPdf(booking: BookingResponse): Promise<void> {
    this.downloadingPdf.set(true);
    this.pdfError.set(null);

    try {
      const { jsPDF } = await import('jspdf');
      const doc = new jsPDF({ orientation: 'portrait', unit: 'mm', format: 'a4' });
      const pageW = doc.internal.pageSize.getWidth();
      const pageH = doc.internal.pageSize.getHeight();

      // Dark PeakPass background
      doc.setFillColor(14, 14, 22);
      doc.rect(0, 0, pageW, pageH, 'F');

      // Card container
      const cardX = 14;
      const cardY = 14;
      const cardW = pageW - 28;
      doc.setFillColor(22, 18, 38);
      doc.setDrawColor(124, 58, 237);
      doc.roundedRect(cardX, cardY, cardW, 250, 4, 4, 'FD');

      // Event poster banner
      const bannerH = 68;
      const posterDataUrl = await this.loadImageAsJpegDataUrl(this.posterFor(booking));
      if (posterDataUrl) {
        doc.addImage(posterDataUrl, 'JPEG', cardX + 0.5, cardY + 0.5, cardW - 1, bannerH);
      } else {
        doc.setFillColor(46, 26, 71);
        doc.rect(cardX + 0.5, cardY + 0.5, cardW - 1, bannerH, 'F');
      }

      // Purple header strip below poster
      let y = cardY + bannerH + 10;
      doc.setTextColor(196, 181, 253);
      doc.setFontSize(9);
      doc.text('PEAKPASS DIGITAL ENTRY TICKET', cardX + 8, y);

      const statusLabel = booking.status === 'CONFIRMED'
        ? (booking.entryUsed ? 'CONFIRMED · ENTRY USED' : 'CONFIRMED · VALID TICKET')
        : booking.status;
      doc.setTextColor(booking.entryUsed ? 252 : 110, booking.entryUsed ? 211 : 231, booking.entryUsed ? 77 : 183);
      doc.text(statusLabel, cardX + cardW - 8, y, { align: 'right' });

      y += 9;
      doc.setTextColor(255, 255, 255);
      doc.setFontSize(18);
      const eventLines = doc.splitTextToSize(booking.eventName, cardW - 16);
      doc.text(eventLines, cardX + 8, y);
      y += eventLines.length * 7 + 1;

      const venueText = booking.eventCity ? `${booking.venue}, ${booking.eventCity}` : booking.venue;
      doc.setTextColor(203, 213, 225);
      doc.setFontSize(10.5);
      doc.text(venueText, cardX + 8, y);
      y += 6;
      doc.text(this.formatDateTime(booking.eventDate), cardX + 8, y);

      // Divider
      y += 7;
      doc.setDrawColor(67, 56, 92);
      doc.line(cardX + 8, y, cardX + cardW - 8, y);

      // Booking details left column
      y += 10;
      const col1X = cardX + 8;
      const col2X = cardX + 66;
      const rows: Array<[string, string]> = [
        ['TICKET HOLDER', booking.userFullName],
        ['BOOKING ID', booking.bookingReference],
        ['ENTRY CODE', booking.entryCode ? this.formatEntryCode(booking.entryCode) : 'N/A'],
        ['TICKET TYPE', booking.ticketTypeName],
        ['QUANTITY', `${booking.quantity} ticket(s)`],
        ['AMOUNT PAID', `INR ${Number(booking.totalAmount).toFixed(2)}`],
        ['ENTRY STATUS', booking.status === 'CONFIRMED' ? (booking.entryUsed ? 'ENTRY USED' : 'VALID TICKET') : booking.status],
        ['BOOKED ON', this.formatInstant(booking.createdAt)]
      ];

      let detailY = y;
      for (const [label, value] of rows) {
        doc.setTextColor(167, 139, 250);
        doc.setFontSize(8);
        doc.text(label, col1X, detailY);
        doc.setTextColor(248, 250, 252);
        doc.setFontSize(10.5);
        doc.text(value, col2X, detailY);
        detailY += 10;
      }

      // Real QR code on right side
      let qrImageUrl = this.qrDataUrl();
      if (!qrImageUrl && booking.status === 'CONFIRMED' && booking.ticketVerificationToken) {
        qrImageUrl = await QRCode.toDataURL(booking.ticketVerificationToken, {
          width: 300,
          margin: 2,
          errorCorrectionLevel: 'M'
        });
      }

      if (qrImageUrl && booking.status === 'CONFIRMED') {
        const qrBoxSize = 54;
        const qrX = cardX + cardW - qrBoxSize - 10;
        const qrY = y - 2;
        doc.setFillColor(255, 255, 255);
        doc.roundedRect(qrX, qrY, qrBoxSize, qrBoxSize, 2, 2, 'F');
        doc.addImage(qrImageUrl, 'PNG', qrX + 2, qrY + 2, qrBoxSize - 4, qrBoxSize - 4);

        doc.setTextColor(221, 214, 254);
        doc.setFontSize(8.5);
        doc.text('SCAN FOR ENTRY', qrX + qrBoxSize / 2, qrY + qrBoxSize + 6, { align: 'center' });
        doc.setTextColor(148, 163, 184);
        doc.setFontSize(7.5);
        const qrSub = booking.entryCode
          ? `CODE: ${this.formatEntryCode(booking.entryCode)}`
          : (booking.entryUsed ? 'ENTRY USED' : 'VALID TICKET');
        doc.text(qrSub, qrX + qrBoxSize / 2, qrY + qrBoxSize + 11, { align: 'center' });
      }

      // Footer
      const footerY = cardY + 236;
      doc.setDrawColor(67, 56, 92);
      doc.line(cardX + 8, footerY - 6, cardX + cardW - 8, footerY - 6);
      doc.setTextColor(167, 139, 250);
      doc.setFontSize(10);
      doc.text('PeakPass', cardX + 8, footerY);
      doc.setTextColor(148, 163, 184);
      doc.setFontSize(8.5);
      doc.text('Verified Single-Use Digital Ticket · Present QR code at entry gate', cardX + cardW - 8, footerY, {
        align: 'right'
      });

      doc.save(`PeakPass-Ticket-${booking.bookingReference}.pdf`);
    } catch {
      this.pdfError.set('Unable to generate ticket PDF right now. Please try again.');
    } finally {
      this.downloadingPdf.set(false);
    }
  }

  private async generateQr(booking: BookingResponse): Promise<void> {
    if (booking.status !== 'CONFIRMED' || !booking.ticketVerificationToken) {
      this.qrDataUrl.set(null);
      return;
    }
    try {
      const url = await QRCode.toDataURL(booking.ticketVerificationToken, {
        width: 260,
        margin: 2,
        errorCorrectionLevel: 'M'
      });
      this.qrDataUrl.set(url);
    } catch {
      this.qrDataUrl.set(null);
    }
  }

  private loadImageAsJpegDataUrl(url: string): Promise<string | null> {
    return new Promise((resolve) => {
      const img = new Image();
      img.crossOrigin = 'anonymous';
      img.onload = () => {
        try {
          const canvas = document.createElement('canvas');
          const targetWidth = 960;
          const aspect = img.naturalWidth > 0 ? img.naturalHeight / img.naturalWidth : 0.45;
          canvas.width = targetWidth;
          canvas.height = Math.max(320, Math.round(targetWidth * aspect));
          const ctx = canvas.getContext('2d');
          if (!ctx) {
            resolve(null);
            return;
          }
          ctx.drawImage(img, 0, 0, canvas.width, canvas.height);
          resolve(canvas.toDataURL('image/jpeg', 0.9));
        } catch {
          resolve(null);
        }
      };
      img.onerror = () => resolve(null);
      img.src = url;
    });
  }

  private formatDateTime(iso: string): string {
    const dt = new Date(iso);
    return Number.isNaN(dt.getTime())
      ? iso
      : dt.toLocaleString('en-IN', {
          weekday: 'short',
          day: 'numeric',
          month: 'short',
          year: 'numeric',
          hour: '2-digit',
          minute: '2-digit'
        });
  }

  private formatInstant(iso: string): string {
    const dt = new Date(iso);
    return Number.isNaN(dt.getTime())
      ? iso
      : dt.toLocaleString('en-IN', {
          day: 'numeric',
          month: 'short',
          year: 'numeric',
          hour: '2-digit',
          minute: '2-digit'
        });
  }
}

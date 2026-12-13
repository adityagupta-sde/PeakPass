import { Component, ElementRef, OnDestroy, ViewChild, inject, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import jsQR from 'jsqr';
import { BookingService } from '../../core/services/booking.service';
import { TicketVerificationResponse } from '../../core/models/peakpass.models';
import { extractErrorMessage } from '../../core/utils/error.util';

@Component({
  selector: 'app-ticket-verifier',
  standalone: true,
  imports: [FormsModule, DatePipe],
  template: `
    <div class="card panel verifier-card">
      <div class="verifier-head">
        <div>
          <span class="eyebrow">Gate Check-In</span>
          <h2>Verify QR Ticket or Entry Code</h2>
        </div>
        <div class="tool-row">
          <button
            type="button"
            class="btn btn-sm"
            (click)="cameraActive() ? stopCamera() : startCamera()">
            {{ cameraActive() ? 'Stop Camera' : 'Scan QR with Camera' }}
          </button>
          <label class="btn btn-sm file-btn">
            Scan QR Image
            <input type="file" accept="image/*" hidden (change)="onQrImageSelected($event)" />
          </label>
        </div>
      </div>

      <form class="filter-bar" (ngSubmit)="submitManual()">
        <input
          type="text"
          [(ngModel)]="codeInput"
          name="codeInput"
          placeholder="Enter 8-char Entry Code (e.g. 8K7M-2P9Q) or QR token (PKT....)" />
        <button type="submit" class="btn btn-primary btn-sm" [disabled]="!codeInput.trim() || verifying()">
          {{ verifying() ? 'Verifying…' : 'Verify & Admit Entry' }}
        </button>
      </form>

      @if (cameraActive()) {
        <div class="camera-box">
          <video #videoEl autoplay playsinline muted></video>
          <canvas #canvasEl hidden></canvas>
          <p class="muted camera-hint">Point camera at the PeakPass ticket QR code…</p>
        </div>
      }

      @if (verifyResult(); as res) {
        <div class="alert alert-success" style="margin-top: 0.9rem; margin-bottom: 0;">
          <strong>{{ res.verificationStatus }}</strong> · {{ res.bookingReference }}
          @if (res.entryCode) {
            · Code <span class="mono">{{ formatEntryCode(res.entryCode) }}</span>
          }
          · {{ res.eventName }} ({{ res.ticketTypeName }} × {{ res.quantity }})
          @if (res.entryUsedAt) {
            · Admitted {{ res.entryUsedAt | date: 'short' }}
          }
        </div>
      }
      @if (verifyError()) {
        <div class="alert alert-error" style="margin-top: 0.9rem; margin-bottom: 0;">{{ verifyError() }}</div>
      }
    </div>
  `,
  styles: [`
    .verifier-card { margin-bottom: 1rem; padding: 1.35rem; }
    .verifier-head {
      display: flex;
      justify-content: space-between;
      align-items: flex-end;
      gap: 1rem;
      flex-wrap: wrap;
      margin-bottom: 0.9rem;
    }
    .verifier-head h2 { margin: 0.2rem 0 0; font-size: 1.2rem; }
    .tool-row { display: flex; gap: 0.55rem; flex-wrap: wrap; }
    .file-btn { cursor: pointer; display: inline-flex; align-items: center; }
    .filter-bar { display: flex; gap: 0.75rem; align-items: center; flex-wrap: wrap; }
    .filter-bar input {
      flex: 1 1 280px;
      padding: 0.55rem 0.8rem;
      background: var(--bg-elevated);
      border: 1px solid var(--border-strong);
      border-radius: 8px;
      color: var(--text);
      font-family: var(--font-mono);
      font-size: 0.88rem;
    }
    .camera-box {
      margin-top: 1rem;
      border: 1px solid var(--border-strong);
      border-radius: 10px;
      overflow: hidden;
      background: #09090d;
      max-width: 420px;
    }
    .camera-box video {
      width: 100%;
      display: block;
      max-height: 280px;
      object-fit: cover;
    }
    .camera-hint {
      font-size: 0.78rem;
      margin: 0;
      padding: 0.5rem 0.75rem;
    }
  `]
})
export class TicketVerifierComponent implements OnDestroy {
  private readonly bookingService = inject(BookingService);

  readonly verified = output<TicketVerificationResponse>();

  @ViewChild('videoEl') private videoRef?: ElementRef<HTMLVideoElement>;
  @ViewChild('canvasEl') private canvasRef?: ElementRef<HTMLCanvasElement>;

  codeInput = '';
  readonly verifying = signal(false);
  readonly cameraActive = signal(false);
  readonly verifyResult = signal<TicketVerificationResponse | null>(null);
  readonly verifyError = signal<string | null>(null);

  private stream: MediaStream | null = null;
  private scanRafId: number | null = null;

  ngOnDestroy(): void {
    this.stopCamera();
  }

  submitManual(): void {
    const raw = this.codeInput.trim();
    if (!raw || this.verifying()) return;
    this.verifyTokenOrCode(raw);
  }

  async startCamera(): Promise<void> {
    this.verifyError.set(null);
    this.verifyResult.set(null);

    if (!navigator.mediaDevices?.getUserMedia) {
      this.verifyError.set('Camera access is not available in this browser. Use Scan QR Image or enter the Entry Code.');
      return;
    }

    try {
      this.stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: 'environment' }
      });
      this.cameraActive.set(true);
      requestAnimationFrame(() => this.attachStreamAndScan());
    } catch {
      this.stopCamera();
      this.verifyError.set('Unable to access camera. Allow camera permission, upload a QR image, or enter the Entry Code.');
    }
  }

  stopCamera(): void {
    if (this.scanRafId !== null) {
      cancelAnimationFrame(this.scanRafId);
      this.scanRafId = null;
    }
    if (this.stream) {
      this.stream.getTracks().forEach((t) => t.stop());
      this.stream = null;
    }
    this.cameraActive.set(false);
  }

  onQrImageSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;

    this.verifyError.set(null);
    this.verifyResult.set(null);

    const url = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      try {
        const canvas = document.createElement('canvas');
        canvas.width = img.naturalWidth;
        canvas.height = img.naturalHeight;
        const ctx = canvas.getContext('2d');
        if (!ctx) {
          this.verifyError.set('Could not read QR image.');
          return;
        }
        ctx.drawImage(img, 0, 0);
        const imageData = ctx.getImageData(0, 0, canvas.width, canvas.height);
        const decoded = jsQR(imageData.data, imageData.width, imageData.height);
        if (!decoded?.data?.trim()) {
          this.verifyError.set('No valid QR code found in the selected image. Try cropping closer or use the Entry Code.');
          return;
        }
        this.verifyTokenOrCode(decoded.data.trim());
      } finally {
        URL.revokeObjectURL(url);
        input.value = '';
      }
    };
    img.onerror = () => {
      URL.revokeObjectURL(url);
      input.value = '';
      this.verifyError.set('Could not load the selected image file.');
    };
    img.src = url;
  }

  formatEntryCode(code: string): string {
    return code.length === 8 ? `${code.slice(0, 4)}-${code.slice(4)}` : code;
  }

  private attachStreamAndScan(): void {
    const video = this.videoRef?.nativeElement;
    if (!video || !this.stream) return;
    video.srcObject = this.stream;

    const tick = () => {
      if (!this.cameraActive() || !this.videoRef || !this.canvasRef) return;
      const vid = this.videoRef.nativeElement;
      const canvas = this.canvasRef.nativeElement;
      if (vid.readyState === vid.HAVE_ENOUGH_DATA && vid.videoWidth > 0) {
        canvas.width = vid.videoWidth;
        canvas.height = vid.videoHeight;
        const ctx = canvas.getContext('2d');
        if (ctx) {
          ctx.drawImage(vid, 0, 0, canvas.width, canvas.height);
          const imageData = ctx.getImageData(0, 0, canvas.width, canvas.height);
          const decoded = jsQR(imageData.data, imageData.width, imageData.height);
          if (decoded?.data?.trim()) {
            this.stopCamera();
            this.verifyTokenOrCode(decoded.data.trim());
            return;
          }
        }
      }
      this.scanRafId = requestAnimationFrame(tick);
    };

    this.scanRafId = requestAnimationFrame(tick);
  }

  private verifyTokenOrCode(tokenOrCode: string): void {
    this.verifying.set(true);
    this.verifyError.set(null);
    this.verifyResult.set(null);

    this.bookingService.verifyTicketEntry(tokenOrCode).subscribe({
      next: (res) => {
        this.verifying.set(false);
        this.verifyResult.set(res);
        this.codeInput = '';
        this.verified.emit(res);
      },
      error: (err) => {
        this.verifying.set(false);
        this.verifyError.set(extractErrorMessage(err));
      }
    });
  }
}

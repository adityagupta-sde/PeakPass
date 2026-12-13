import { Component, OnDestroy, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../core/services/auth.service';
import { extractErrorMessage } from '../../core/utils/error.util';

@Component({
  selector: 'app-email-otp-verification',
  standalone: true,
  imports: [FormsModule],
  template: `
    <div class="card otp-panel">
      <div class="otp-head">
        <div>
          <span class="eyebrow">Email Verification</span>
          <h2>Verify Your Email with 6-Digit OTP</h2>
        </div>
        <span class="otp-pill" [class.verified]="verifiedState()" [class.sent]="otpSent() && !verifiedState()">
          @if (verifiedState()) {
            Email Verified
          } @else if (otpSent()) {
            OTP Sent
          } @else {
            Email Not Verified
          }
        </span>
      </div>

      <p class="muted otp-copy">
        Enter the 6-digit verification code sent to <strong>{{ displayEmail() }}</strong>.
        No links to click — enter or paste your code directly below. Valid for 5 minutes.
      </p>

      @if (successMsg()) {
        <div class="alert alert-success">{{ successMsg() }}</div>
      }
      @if (errorMsg()) {
        <div class="alert alert-error">{{ errorMsg() }}</div>
      }

      @if (!verifiedState()) {
        <div class="send-row">
          <button
            type="button"
            class="btn"
            [class.btn-primary]="!otpSent()"
            [disabled]="sending() || cooldownSeconds() > 0"
            (click)="sendOtp()">
            @if (sending()) {
              Sending OTP…
            } @else if (cooldownSeconds() > 0) {
              Resend OTP in {{ cooldownSeconds() }}s
            } @else if (otpSent()) {
              Resend OTP
            } @else {
              Send OTP
            }
          </button>
          @if (otpSent() && expiresHint()) {
            <span class="muted mono exp-note">{{ expiresHint() }}</span>
          }
        </div>

        @if (otpSent()) {
          <form class="verify-form" (ngSubmit)="submitOtp()" novalidate>
            <div class="field otp-field">
              <label for="email-otp-input">6-Digit Verification OTP</label>
              <input
                id="email-otp-input"
                type="text"
                inputmode="numeric"
                autocomplete="one-time-code"
                maxlength="6"
                placeholder="123456"
                [ngModel]="otpValue()"
                (ngModelChange)="onOtpChange($event)"
                (paste)="onOtpPaste($event)"
                name="otpCode" />
            </div>

            <button
              type="submit"
              class="btn btn-primary"
              [disabled]="verifying() || otpValue().length !== 6">
              {{ verifying() ? 'Verifying…' : 'Verify Email' }}
            </button>
          </form>
        }
      }
    </div>
  `,
  styles: [`
    .otp-panel { padding: 1.6rem; border-color: var(--border-strong); }
    .otp-head {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 1rem;
      flex-wrap: wrap;
      margin-bottom: 0.75rem;
    }
    .otp-head h2 { margin: 0.25rem 0 0; font-size: 1.3rem; }
    .otp-copy { margin: 0 0 1.1rem; max-width: 60ch; font-size: 0.92rem; }
    .otp-pill {
      display: inline-block;
      padding: 0.2rem 0.6rem;
      border-radius: 4px;
      font-family: var(--font-mono);
      font-size: 0.72rem;
      background: rgba(251, 191, 36, 0.12);
      border: 1px solid rgba(251, 191, 36, 0.38);
      color: #fcd34d;
    }
    .otp-pill.sent {
      background: rgba(124, 58, 237, 0.16);
      border-color: rgba(167, 139, 250, 0.45);
      color: #ddd6fe;
    }
    .otp-pill.verified {
      background: rgba(52, 211, 153, 0.12);
      border-color: rgba(52, 211, 153, 0.35);
      color: #6ee7b7;
    }
    .send-row {
      display: flex;
      align-items: center;
      gap: 0.9rem;
      flex-wrap: wrap;
      margin-top: 0.35rem;
    }
    .exp-note { font-size: 0.78rem; }
    .verify-form {
      display: flex;
      align-items: flex-end;
      gap: 0.9rem;
      flex-wrap: wrap;
      margin-top: 1.25rem;
      padding-top: 1.1rem;
      border-top: 1px dashed var(--border);
    }
    .otp-field { margin-bottom: 0; width: 220px; }
    .otp-field input {
      font-family: var(--font-mono);
      font-size: 1.35rem;
      letter-spacing: 0.32em;
      text-align: center;
      padding: 0.6rem 0.85rem;
    }
    @media (max-width: 560px) {
      .otp-field { width: 100%; }
      .verify-form button { width: 100%; }
    }
  `]
})
export class EmailOtpVerificationComponent implements OnDestroy {
  private readonly auth = inject(AuthService);

  readonly email = input<string>('');
  readonly verified = output<void>();

  readonly sending = signal(false);
  readonly verifying = signal(false);
  readonly otpSent = signal(false);
  readonly verifiedState = signal(false);
  readonly cooldownSeconds = signal(0);
  readonly otpValue = signal('');
  readonly maskedFromServer = signal<string | null>(null);
  readonly expiresHint = signal<string | null>(null);
  readonly successMsg = signal<string | null>(null);
  readonly errorMsg = signal<string | null>(null);

  readonly displayEmail = computed(() => {
    const fromServer = this.maskedFromServer();
    if (fromServer) return fromServer;
    return this.maskLocalEmail(this.email());
  });

  private timerId: ReturnType<typeof setInterval> | null = null;

  ngOnDestroy(): void {
    this.stopTimer();
  }

  sendOtp(): void {
    this.sending.set(true);
    this.errorMsg.set(null);
    this.successMsg.set(null);

    this.auth.sendVerificationOtp().subscribe({
      next: (res) => {
        this.sending.set(false);
        this.maskedFromServer.set(res.maskedEmail);
        if (res.alreadyVerified || res.emailVerified) {
          this.verifiedState.set(true);
          this.successMsg.set(res.message);
          this.auth.refreshMe().subscribe({ error: () => {} });
          this.verified.emit();
          return;
        }
        this.otpSent.set(true);
        this.otpValue.set('');
        this.successMsg.set(res.message);
        this.expiresHint.set('Expires in 5 minutes');
        if (res.resendAvailableAt) {
          const secs = Math.max(1, Math.ceil((Date.parse(res.resendAvailableAt) - Date.now()) / 1000));
          this.startCooldown(secs);
        } else {
          this.startCooldown(60);
        }
      },
      error: (err) => {
        this.sending.set(false);
        this.errorMsg.set(extractErrorMessage(err));
      }
    });
  }

  onOtpChange(raw: string): void {
    const digits = (raw ?? '').replace(/\D+/g, '').slice(0, 6);
    this.otpValue.set(digits);
    this.errorMsg.set(null);
  }

  onOtpPaste(event: ClipboardEvent): void {
    const pasted = event.clipboardData?.getData('text') ?? '';
    const digits = pasted.replace(/\D+/g, '').slice(0, 6);
    if (digits.length > 0) {
      event.preventDefault();
      this.otpValue.set(digits);
      this.errorMsg.set(null);
    }
  }

  submitOtp(): void {
    const otp = this.otpValue().trim();
    if (!/^\d{6}$/.test(otp)) {
      this.errorMsg.set('Please enter a valid 6-digit OTP.');
      return;
    }

    this.verifying.set(true);
    this.errorMsg.set(null);
    this.successMsg.set(null);

    this.auth.verifyEmailOtp(otp).subscribe({
      next: (res) => {
        this.verifying.set(false);
        this.verifiedState.set(true);
        this.stopTimer();
        this.successMsg.set(res.message || 'Email verified successfully');
        this.verified.emit();
      },
      error: (err) => {
        this.verifying.set(false);
        this.errorMsg.set(extractErrorMessage(err));
      }
    });
  }

  private startCooldown(seconds: number): void {
    this.stopTimer();
    this.cooldownSeconds.set(seconds);
    this.timerId = setInterval(() => {
      const next = this.cooldownSeconds() - 1;
      if (next <= 0) {
        this.cooldownSeconds.set(0);
        this.stopTimer();
      } else {
        this.cooldownSeconds.set(next);
      }
    }, 1000);
  }

  private stopTimer(): void {
    if (this.timerId) {
      clearInterval(this.timerId);
      this.timerId = null;
    }
  }

  private maskLocalEmail(raw: string): string {
    const trimmed = (raw ?? '').trim();
    if (!trimmed.includes('@')) return trimmed || 'your registered email';
    const [local, domain] = trimmed.split('@', 2);
    const maskedLocal = local.length <= 2 ? `${local.charAt(0)}*` : `${local.slice(0, 2)}***`;
    return `${maskedLocal}@${domain}`;
  }
}

import { Component, OnInit, inject, signal } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { LogoComponent } from '../../shared/components/logo.component';
import { extractErrorMessage } from '../../core/utils/error.util';

function passwordsMatchValidator(control: AbstractControl): ValidationErrors | null {
  const password = control.get('password')?.value;
  const confirm = control.get('confirmPassword')?.value;
  if (!password || !confirm) return null;
  return password === confirm ? null : { passwordMismatch: true };
}

@Component({
  selector: 'app-auth',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink, LogoComponent],
  template: `
    <section class="auth-shell">
      <div class="container auth-wrap">
        <div class="card auth-card">
          <div class="auth-brand">
            <a routerLink="/" aria-label="PeakPass Home">
              <app-logo />
            </a>
          </div>

          <span class="eyebrow">
            @if (mode() === 'admin-login') {
              Administrator Portal
            } @else if (mode() === 'login') {
              User Login
            } @else {
              User Registration
            }
          </span>

          <h1>
            @if (mode() === 'admin-login') {
              Admin Login
            } @else if (mode() === 'login') {
              Sign in to PeakPass
            } @else {
              Create PeakPass Account
            }
          </h1>

          <p class="auth-sub muted">
            @if (mode() === 'admin-login') {
              Restricted access for the single platform administrator account.
            } @else if (mode() === 'login') {
              Sign in with one account to book event tickets or host your own events.
            } @else {
              Create one account to browse events, book tickets, and host events whenever you are ready.
            }
          </p>

          @if (error()) {
            <div class="alert alert-error" role="alert">{{ error() }}</div>
          }

          @if (mode() === 'login' || mode() === 'admin-login') {
            <form [formGroup]="loginForm" (ngSubmit)="submitLogin()" novalidate>
              <div class="field">
                <label for="login-email">Email Address</label>
                <input
                  id="login-email"
                  type="email"
                  formControlName="email"
                  autocomplete="email"
                  placeholder="you@example.com" />
                @if (showError(loginForm.controls.email)) {
                  <span class="field-error">Enter a valid email address.</span>
                }
              </div>

              <div class="field">
                <label for="login-password">Password</label>
                <div class="password-wrap">
                  <input
                    id="login-password"
                    [type]="showLoginPassword() ? 'text' : 'password'"
                    formControlName="password"
                    autocomplete="current-password"
                    placeholder="Enter your password" />
                  <button
                    type="button"
                    class="eye-btn"
                    [attr.aria-label]="showLoginPassword() ? 'Hide password' : 'Show password'"
                    [attr.aria-pressed]="showLoginPassword()"
                    (click)="showLoginPassword.set(!showLoginPassword())">
                    @if (showLoginPassword()) {
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
                        <path stroke-linecap="round" stroke-linejoin="round" d="M3 3l18 18M10.58 10.58a2 2 0 002.83 2.83M9.88 4.24A10.94 10.94 0 0112 4c5 0 9.27 3.11 11 8a11.83 11.83 0 01-2.16 3.59M6.61 6.61A11.84 11.84 0 001 12c1.73 4.89 6 8 11 8a10.94 10.94 0 004.76-1.08" />
                      </svg>
                    } @else {
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
                        <path stroke-linecap="round" stroke-linejoin="round" d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" />
                        <circle cx="12" cy="12" r="3" />
                      </svg>
                    }
                  </button>
                </div>
                @if (showError(loginForm.controls.password)) {
                  <span class="field-error">Password is required.</span>
                }
              </div>

              <button type="submit" class="btn btn-primary full-width" [disabled]="submitting()">
                {{ submitting() ? 'Signing In…' : (mode() === 'admin-login' ? 'Sign In as Admin' : 'User Login') }}
              </button>
            </form>

            @if (mode() === 'login') {
              <p class="switch-link">
                New to PeakPass? <a routerLink="/register">Create an account</a>
              </p>
              <p class="switch-link" style="margin-top: 0.65rem;">
                Platform administrator? <a routerLink="/admin-login">Admin Login</a>
              </p>
            } @else {
              <p class="switch-link">
                Looking for user or host access? <a routerLink="/login">Back to User Login</a>
              </p>
            }
          } @else {
            <form [formGroup]="registerForm" (ngSubmit)="submitRegister()" novalidate>
              <div class="field">
                <label for="reg-name">Full Name</label>
                <input
                  id="reg-name"
                  type="text"
                  formControlName="fullName"
                  autocomplete="name"
                  placeholder="Aarav Sharma" />
                @if (showError(registerForm.controls.fullName)) {
                  <span class="field-error">Full name is required (max 150 characters).</span>
                }
              </div>

              <div class="field">
                <label for="reg-email">Email Address</label>
                <input
                  id="reg-email"
                  type="email"
                  formControlName="email"
                  autocomplete="email"
                  placeholder="aarav@example.com" />
                @if (showError(registerForm.controls.email)) {
                  <span class="field-error">Enter a valid email address.</span>
                }
              </div>

              <div class="field">
                <label for="reg-phone">Phone (optional)</label>
                <input
                  id="reg-phone"
                  type="tel"
                  formControlName="phone"
                  autocomplete="tel"
                  placeholder="+91 9876543210" />
              </div>

              <div class="field">
                <label for="reg-pass">Password (min 8 characters)</label>
                <div class="password-wrap">
                  <input
                    id="reg-pass"
                    [type]="showRegPassword() ? 'text' : 'password'"
                    formControlName="password"
                    autocomplete="new-password"
                    placeholder="At least 8 characters" />
                  <button
                    type="button"
                    class="eye-btn"
                    [attr.aria-label]="showRegPassword() ? 'Hide password' : 'Show password'"
                    [attr.aria-pressed]="showRegPassword()"
                    (click)="showRegPassword.set(!showRegPassword())">
                    @if (showRegPassword()) {
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
                        <path stroke-linecap="round" stroke-linejoin="round" d="M3 3l18 18M10.58 10.58a2 2 0 002.83 2.83M9.88 4.24A10.94 10.94 0 0112 4c5 0 9.27 3.11 11 8a11.83 11.83 0 01-2.16 3.59M6.61 6.61A11.84 11.84 0 001 12c1.73 4.89 6 8 11 8a10.94 10.94 0 004.76-1.08" />
                      </svg>
                    } @else {
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
                        <path stroke-linecap="round" stroke-linejoin="round" d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" />
                        <circle cx="12" cy="12" r="3" />
                      </svg>
                    }
                  </button>
                </div>
                @if (showError(registerForm.controls.password)) {
                  <span class="field-error">Password must be at least 8 characters long.</span>
                }
              </div>

              <div class="field">
                <label for="reg-confirm">Confirm Password</label>
                <div class="password-wrap">
                  <input
                    id="reg-confirm"
                    [type]="showRegConfirmPassword() ? 'text' : 'password'"
                    formControlName="confirmPassword"
                    autocomplete="new-password"
                    placeholder="Re-enter your password" />
                  <button
                    type="button"
                    class="eye-btn"
                    [attr.aria-label]="showRegConfirmPassword() ? 'Hide confirm password' : 'Show confirm password'"
                    [attr.aria-pressed]="showRegConfirmPassword()"
                    (click)="showRegConfirmPassword.set(!showRegConfirmPassword())">
                    @if (showRegConfirmPassword()) {
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
                        <path stroke-linecap="round" stroke-linejoin="round" d="M3 3l18 18M10.58 10.58a2 2 0 002.83 2.83M9.88 4.24A10.94 10.94 0 0112 4c5 0 9.27 3.11 11 8a11.83 11.83 0 01-2.16 3.59M6.61 6.61A11.84 11.84 0 001 12c1.73 4.89 6 8 11 8a10.94 10.94 0 004.76-1.08" />
                      </svg>
                    } @else {
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
                        <path stroke-linecap="round" stroke-linejoin="round" d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" />
                        <circle cx="12" cy="12" r="3" />
                      </svg>
                    }
                  </button>
                </div>
                @if (registerForm.hasError('passwordMismatch') && (registerForm.controls.confirmPassword.dirty || submitted())) {
                  <span class="field-error">Passwords do not match.</span>
                }
              </div>

              <button type="submit" class="btn btn-primary full-width" [disabled]="submitting()">
                {{ submitting() ? 'Creating Account…' : 'Create Account' }}
              </button>
            </form>

            <p class="switch-link">
              Already have an account? <a routerLink="/login">User Login</a>
            </p>
          }
        </div>
      </div>
    </section>
  `,
  styles: [`
    .auth-shell {
      padding: 2.75rem 0 4rem;
      min-height: calc(100vh - 180px);
      background: var(--bg);
      display: flex;
      align-items: center;
    }
    .auth-wrap {
      display: flex;
      justify-content: center;
    }
    .auth-card {
      width: 100%;
      max-width: 450px;
      padding: 2rem;
      background: var(--surface);
      border-color: var(--border-strong);
    }
    .auth-brand {
      margin-bottom: 1.35rem;
    }
    .auth-card h1 {
      font-size: 1.65rem;
      margin: 0.35rem 0 0.35rem;
    }
    .auth-sub {
      margin: 0 0 1.35rem;
      font-size: 0.88rem;
    }
    .password-wrap {
      position: relative;
      display: flex;
      align-items: center;
    }
    .password-wrap input {
      padding-right: 2.8rem;
    }
    .eye-btn {
      position: absolute;
      right: 0.5rem;
      width: 34px;
      height: 34px;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      background: transparent;
      border: none;
      border-radius: 6px;
      color: var(--muted);
      cursor: pointer;
    }
    .eye-btn:hover {
      color: var(--text);
      background: rgba(255, 255, 255, 0.06);
    }
    .eye-btn svg {
      width: 18px;
      height: 18px;
    }
    .full-width {
      width: 100%;
      margin-top: 0.5rem;
      padding-top: 0.78rem;
      padding-bottom: 0.78rem;
    }
    .switch-link {
      margin: 1.3rem 0 0;
      font-size: 0.88rem;
      color: var(--muted);
      text-align: center;
    }
    .switch-link a {
      color: var(--accent-bright);
      font-weight: 600;
    }
    .switch-link a:hover {
      text-decoration: underline;
    }
  `]
})
export class AuthComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly mode = signal<'login' | 'admin-login' | 'register'>('login');
  readonly submitting = signal(false);
  readonly submitted = signal(false);
  readonly error = signal<string | null>(null);
  readonly showLoginPassword = signal(false);
  readonly showRegPassword = signal(false);
  readonly showRegConfirmPassword = signal(false);
  private redirectUrl: string | null = null;

  readonly loginForm = this.fb.nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
    password: ['', [Validators.required]]
  });

  readonly registerForm = this.fb.nonNullable.group(
    {
      fullName: ['', [Validators.required, Validators.maxLength(150)]],
      email: ['', [Validators.required, Validators.email]],
      phone: [''],
      password: ['', [Validators.required, Validators.minLength(8)]],
      confirmPassword: ['', [Validators.required]]
    },
    { validators: passwordsMatchValidator }
  );

  ngOnInit(): void {
    const routeMode = this.route.snapshot.data['mode'] as 'login' | 'admin-login' | 'register' | undefined;
    this.mode.set(routeMode ?? 'login');
    this.redirectUrl = this.route.snapshot.queryParamMap.get('redirect');
  }

  showError(control: AbstractControl): boolean {
    return control.invalid && (control.dirty || control.touched || this.submitted());
  }

  submitLogin(): void {
    this.submitted.set(true);
    if (this.loginForm.invalid) {
      this.loginForm.markAllAsTouched();
      return;
    }
    this.submitting.set(true);
    this.error.set(null);

    const expectedRole = this.mode() === 'admin-login' ? 'ADMIN' : 'USER';
    this.auth.login({ ...this.loginForm.getRawValue(), expectedRole }).subscribe({
      next: (res) => {
        this.submitting.set(false);
        if (this.redirectUrl) {
          this.router.navigateByUrl(this.redirectUrl);
          return;
        }
        if (res.user.role === 'ADMIN') {
          this.router.navigate(['/admin']);
        } else if (res.user.role === 'HOST') {
          this.router.navigate(['/host/dashboard']);
        } else {
          this.router.navigate(['/events']);
        }
      },
      error: (err) => {
        this.submitting.set(false);
        this.error.set(extractErrorMessage(err));
      }
    });
  }

  submitRegister(): void {
    this.submitted.set(true);
    if (this.registerForm.invalid) {
      this.registerForm.markAllAsTouched();
      return;
    }
    this.submitting.set(true);
    this.error.set(null);

    const { fullName, email, phone, password } = this.registerForm.getRawValue();
    this.auth.register({ fullName, email, phone, password }).subscribe({
      next: () => {
        this.submitting.set(false);
        this.router.navigateByUrl(this.redirectUrl || '/events');
      },
      error: (err) => {
        this.submitting.set(false);
        this.error.set(extractErrorMessage(err));
      }
    });
  }
}

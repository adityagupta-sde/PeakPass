import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';
import { map, switchMap, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  AuthResponse,
  SendVerificationEmailResponse,
  UserResponse,
  UserRole,
  VerifyEmailResponse
} from '../models/peakpass.models';

const TOKEN_KEY = 'peakpass_jwt_token';
const USER_KEY = 'peakpass_user';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly baseUrl = `${environment.apiBaseUrl}/auth`;

  private readonly _token = signal<string | null>(null);
  private readonly _user = signal<UserResponse | null>(null);

  readonly token = this._token.asReadonly();
  readonly currentUser = this._user.asReadonly();
  readonly isAuthenticated = computed(() => !!this._token() && !!this._user());
  readonly isAdmin = computed(() => this._user()?.role === 'ADMIN');
  readonly isHost = computed(() => this._user()?.role === 'HOST');
  readonly isEmailVerified = computed(() => !!this._user()?.emailVerified);
  readonly isStandardUser = computed(() => {
    const role = this._user()?.role;
    return role === 'USER' || role === 'CUSTOMER';
  });
  readonly canManageHostEvents = computed(() => {
    const role = this._user()?.role;
    return role === 'HOST' || role === 'ADMIN';
  });

  constructor() {
    this.clearLegacySharedStorage();
    const restoredToken = this.readStoredToken();
    const restoredUser = restoredToken ? this.readStoredUser() : null;
    if (restoredToken && restoredUser) {
      this._token.set(restoredToken);
      this._user.set(restoredUser);
    } else {
      this.clearTabSessionStorage();
    }
  }

  register(payload: { fullName: string; email: string; password: string; phone?: string }) {
    return this.http
      .post<AuthResponse>(`${this.baseUrl}/register`, payload)
      .pipe(tap((res) => this.applySession(res)));
  }

  login(payload: { email: string; password: string; expectedRole?: UserRole }) {
    return this.http
      .post<AuthResponse>(`${this.baseUrl}/login`, payload)
      .pipe(tap((res) => this.applySession(res)));
  }

  refreshMe() {
    return this.http.get<UserResponse>(`${this.baseUrl}/me`).pipe(
      tap((user) => {
        const tokenRole = this.readJwtRole(this._token());
        this.updateUser(user);
        if (tokenRole && user.role !== tokenRole) {
          this.refreshSession().subscribe({ error: () => {} });
        }
      })
    );
  }

  refreshSession() {
    return this.http
      .post<AuthResponse>(`${this.baseUrl}/refresh`, {})
      .pipe(tap((res) => this.applySession(res)));
  }

  sendVerificationOtp() {
    return this.http.post<SendVerificationEmailResponse>(`${this.baseUrl}/email-verification/send-otp`, {});
  }

  verifyEmailOtp(otp: string) {
    return this.http
      .post<VerifyEmailResponse>(`${this.baseUrl}/email-verification/verify-otp`, { otp })
      .pipe(switchMap((res) => this.refreshMe().pipe(map(() => res))));
  }

  updateUser(user: UserResponse | null | undefined): void {
    if (!user) return;
    this._user.set(user);
    try {
      sessionStorage.setItem(USER_KEY, JSON.stringify(user));
    } catch {
      // Ignore storage quota issues safely
    }
  }

  applySession(res: Partial<AuthResponse> | null | undefined): boolean {
    if (!res || typeof res !== 'object') {
      return false;
    }
    const token = typeof res.token === 'string' && res.token.trim().length > 0 ? res.token : null;
    const user = res.user ?? null;

    if (token && user && !this.isJwtExpired(token)) {
      this._token.set(token);
      this._user.set(user);
      try {
        sessionStorage.setItem(TOKEN_KEY, token);
        sessionStorage.setItem(USER_KEY, JSON.stringify(user));
      } catch {
        // Ignore storage write issues
      }
      return true;
    }

    if (user) {
      this.updateUser(user);
    }
    return false;
  }

  logout(redirectToLogin = false): void {
    this._token.set(null);
    this._user.set(null);
    this.clearTabSessionStorage();
    if (redirectToLogin) {
      this.router.navigate(['/login']);
    }
  }

  private clearTabSessionStorage(): void {
    try {
      sessionStorage.removeItem(TOKEN_KEY);
      sessionStorage.removeItem(USER_KEY);
    } catch {
      // Ignore storage access issues
    }
  }

  private clearLegacySharedStorage(): void {
    try {
      localStorage.removeItem(TOKEN_KEY);
      localStorage.removeItem(USER_KEY);
    } catch {
      // Ignore storage access issues
    }
  }

  private readStoredToken(): string | null {
    try {
      const token = sessionStorage.getItem(TOKEN_KEY);
      if (!token || this.isJwtExpired(token)) {
        return null;
      }
      return token;
    } catch {
      return null;
    }
  }

  private readStoredUser(): UserResponse | null {
    try {
      const raw = sessionStorage.getItem(USER_KEY);
      return raw ? (JSON.parse(raw) as UserResponse) : null;
    } catch {
      return null;
    }
  }

  private isJwtExpired(token: string): boolean {
    try {
      const payload = this.decodeJwtPayload(token);
      if (!payload) return true;
      if (typeof payload.exp !== 'number') return false;
      return payload.exp * 1000 <= Date.now();
    } catch {
      return true;
    }
  }

  private readJwtRole(token: string | null): UserRole | null {
    if (!token) return null;
    const payload = this.decodeJwtPayload(token);
    return typeof payload?.role === 'string' ? (payload.role as UserRole) : null;
  }

  private decodeJwtPayload(token: string): { exp?: number; role?: string } | null {
    try {
      const parts = token.split('.');
      if (parts.length !== 3) return null;
      const base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/');
      const padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4);
      return JSON.parse(atob(padded)) as { exp?: number; role?: string };
    } catch {
      return null;
    }
  }
}

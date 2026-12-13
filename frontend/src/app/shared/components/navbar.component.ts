import { Component, ElementRef, HostListener, OnDestroy, effect, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive } from '@angular/router';
import { AdminService } from '../../core/services/admin.service';
import { AuthService } from '../../core/services/auth.service';
import { LogoComponent } from './logo.component';

@Component({
  selector: 'app-navbar',
  standalone: true,
  imports: [RouterLink, RouterLinkActive, LogoComponent],
  template: `
    <header class="navbar">
      <div class="container nav-inner">
        <a routerLink="/" class="brand-link" aria-label="PeakPass Home" (click)="closeMenus()">
          <app-logo />
        </a>

        <nav class="nav-links" aria-label="Primary navigation">
          <a routerLink="/" routerLinkActive="active" [routerLinkActiveOptions]="{ exact: true }">Home</a>
          <a routerLink="/events" routerLinkActive="active">Explore Events</a>
          @if (auth.isAuthenticated()) {
            <a routerLink="/my-bookings" routerLinkActive="active">My Bookings</a>
          }
          @if (auth.isHost()) {
            <a routerLink="/host/dashboard" routerLinkActive="active">Host Dashboard</a>
          } @else if (!auth.isAdmin()) {
            <a routerLink="/host/apply" routerLinkActive="active">Host an Event</a>
          }
          @if (auth.isAdmin()) {
            <a routerLink="/admin" routerLinkActive="active" class="admin-nav-link">
              <span>Admin</span>
              @if (adminService.pendingHostCount() > 0) {
                <span class="nav-badge" aria-label="Pending host approval requests">{{ adminService.pendingHostCount() }}</span>
              }
            </a>
          }
        </nav>

        <div class="nav-right">
          @if (auth.isAuthenticated()) {
            <div class="profile-wrap">
              <button
                type="button"
                class="profile-trigger"
                [attr.aria-expanded]="profileOpen()"
                aria-haspopup="menu"
                (click)="toggleProfile($event)">
                <span class="avatar-circle">{{ userInitial() }}</span>
                <span class="user-name">{{ auth.currentUser()?.fullName }}</span>
                <svg class="chevron" viewBox="0 0 20 20" fill="currentColor" aria-hidden="true">
                  <path fill-rule="evenodd" d="M5.23 7.21a.75.75 0 011.06.02L10 11.168l3.71-3.938a.75.75 0 111.08 1.04l-4.25 4.5a.75.75 0 01-1.08 0l-4.25-4.5a.75.75 0 01.02-1.06z" clip-rule="evenodd" />
                </svg>
              </button>

              @if (profileOpen()) {
                <div class="profile-menu card" role="menu">
                  <div class="profile-head">
                    <strong>{{ auth.currentUser()?.fullName }}</strong>
                    <span class="muted">{{ auth.currentUser()?.email }}</span>
                    <span class="mono" style="font-size: 0.7rem; color: #c4b5fd; margin-top: 0.25rem;">{{ auth.currentUser()?.role }}</span>
                  </div>
                  <hr class="menu-sep" />
                  <a routerLink="/profile" role="menuitem" class="menu-item" (click)="closeMenus()">
                    Profile
                  </a>
                  <a routerLink="/my-bookings" role="menuitem" class="menu-item" (click)="closeMenus()">
                    My Bookings
                  </a>
                  @if (auth.isHost()) {
                    <a routerLink="/host/dashboard" role="menuitem" class="menu-item" (click)="closeMenus()">
                      Host Dashboard
                    </a>
                  } @else if (!auth.isAdmin()) {
                    <a routerLink="/host/apply" role="menuitem" class="menu-item" (click)="closeMenus()">
                      Host an Event
                    </a>
                  }
                  @if (auth.isAdmin()) {
                    <a routerLink="/admin" role="menuitem" class="menu-item" (click)="closeMenus()">
                      <span>Admin Console</span>
                      @if (adminService.pendingHostCount() > 0) {
                        <span class="nav-badge">{{ adminService.pendingHostCount() }}</span>
                      }
                    </a>
                  }
                  <button type="button" role="menuitem" class="menu-item danger" (click)="logout()">
                    Logout
                  </button>
                </div>
              }
            </div>
          } @else {
            <div class="auth-actions">
              <a routerLink="/login" class="login-link">User Login</a>
              <a routerLink="/admin-login" class="login-link">Admin Login</a>
              <a routerLink="/register" class="btn btn-primary btn-sm">Register</a>
            </div>
          }

          <button
            type="button"
            class="mobile-toggle"
            [attr.aria-expanded]="mobileOpen()"
            aria-label="Toggle navigation menu"
            (click)="mobileOpen.set(!mobileOpen())">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
              @if (mobileOpen()) {
                <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
              } @else {
                <path stroke-linecap="round" stroke-linejoin="round" d="M4 6h16M4 12h16M4 18h16" />
              }
            </svg>
          </button>
        </div>
      </div>

      @if (mobileOpen()) {
        <div class="mobile-drawer">
          <div class="container mobile-links">
            <a routerLink="/" (click)="closeMenus()">Home</a>
            <a routerLink="/events" (click)="closeMenus()">Explore Events</a>
            @if (auth.isAuthenticated()) {
              <a routerLink="/my-bookings" (click)="closeMenus()">My Bookings</a>
              <a routerLink="/profile" (click)="closeMenus()">Profile</a>
              @if (auth.isHost()) {
                <a routerLink="/host/dashboard" (click)="closeMenus()">Host Dashboard</a>
              } @else if (!auth.isAdmin()) {
                <a routerLink="/host/apply" (click)="closeMenus()">Host an Event</a>
              }
              @if (auth.isAdmin()) {
                <a routerLink="/admin" class="admin-nav-link" (click)="closeMenus()">
                  <span>Admin Console</span>
                  @if (adminService.pendingHostCount() > 0) {
                    <span class="nav-badge">{{ adminService.pendingHostCount() }}</span>
                  }
                </a>
              }
              <button type="button" class="btn btn-danger btn-sm mobile-logout" (click)="logout()">Logout</button>
            } @else {
              <a routerLink="/host/apply" (click)="closeMenus()">Host an Event</a>
              <div class="mobile-auth-row">
                <a routerLink="/login" class="btn btn-sm" (click)="closeMenus()">User Login</a>
                <a routerLink="/admin-login" class="btn btn-sm" (click)="closeMenus()">Admin Login</a>
                <a routerLink="/register" class="btn btn-primary btn-sm" (click)="closeMenus()">Register</a>
              </div>
            }
          </div>
        </div>
      }
    </header>
  `,
  styles: [`
    .navbar {
      position: sticky;
      top: 0;
      z-index: 50;
      background: rgba(11, 11, 16, 0.92);
      backdrop-filter: blur(10px);
      border-bottom: 1px solid var(--border);
    }
    .nav-inner {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 1.5rem;
      min-height: 70px;
    }
    .brand-link {
      display: inline-flex;
      align-items: center;
      flex-shrink: 0;
    }
    .nav-links {
      display: flex;
      align-items: center;
      gap: 1.85rem;
    }
    .nav-links a {
      font-size: 0.9rem;
      font-weight: 500;
      color: var(--text-secondary);
      padding: 0.35rem 0;
      border-bottom: 2px solid transparent;
      transition: color 150ms ease, border-color 150ms ease;
    }
    .nav-links a:hover,
    .nav-links a.active {
      color: var(--text);
      border-bottom-color: var(--accent-bright);
    }
    .admin-nav-link {
      display: inline-flex;
      align-items: center;
      gap: 0.45rem;
    }
    .nav-badge {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      min-width: 20px;
      height: 20px;
      padding: 0 0.42rem;
      border-radius: 999px;
      background: #f59e0b;
      color: #111116;
      font-family: var(--font-mono);
      font-size: 0.72rem;
      font-weight: 700;
      line-height: 1;
    }
    .nav-right {
      display: flex;
      align-items: center;
      gap: 0.85rem;
    }
    .auth-actions {
      display: flex;
      align-items: center;
      gap: 0.9rem;
    }
    .login-link {
      font-size: 0.9rem;
      font-weight: 600;
      color: var(--text-secondary);
      padding: 0.4rem 0.65rem;
    }
    .login-link:hover {
      color: var(--text);
    }
    .profile-wrap {
      position: relative;
    }
    .profile-trigger {
      display: inline-flex;
      align-items: center;
      gap: 0.55rem;
      padding: 0.35rem 0.7rem 0.35rem 0.4rem;
      background: var(--surface);
      border: 1px solid var(--border-strong);
      border-radius: 999px;
      color: var(--text);
      cursor: pointer;
      font-family: var(--font-sans);
      font-size: 0.86rem;
      font-weight: 500;
    }
    .profile-trigger:hover {
      background: var(--surface-hover);
      border-color: rgba(255, 255, 255, 0.28);
    }
    .avatar-circle {
      width: 28px;
      height: 28px;
      border-radius: 999px;
      background: var(--accent-gradient);
      color: #fff;
      font-size: 0.76rem;
      font-weight: 700;
      display: inline-flex;
      align-items: center;
      justify-content: center;
    }
    .user-name {
      max-width: 140px;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .chevron {
      width: 16px;
      height: 16px;
      color: var(--muted);
    }
    .profile-menu {
      position: absolute;
      right: 0;
      top: calc(100% + 0.55rem);
      min-width: 220px;
      padding: 0.5rem;
      z-index: 60;
      background: var(--bg-elevated);
      border: 1px solid var(--border-strong);
      box-shadow: var(--shadow-md);
    }
    .profile-head {
      padding: 0.5rem 0.65rem;
      display: flex;
      flex-direction: column;
      gap: 0.15rem;
      font-size: 0.84rem;
    }
    .profile-head span {
      font-size: 0.76rem;
      word-break: break-all;
    }
    .menu-sep {
      border: 0;
      border-top: 1px solid var(--border);
      margin: 0.35rem 0;
    }
    .menu-item {
      display: block;
      width: 100%;
      text-align: left;
      padding: 0.55rem 0.65rem;
      border: none;
      background: transparent;
      color: var(--text-secondary);
      font-family: var(--font-sans);
      font-size: 0.86rem;
      font-weight: 500;
      border-radius: 6px;
      cursor: pointer;
    }
    .menu-item:hover {
      background: var(--surface-hover);
      color: var(--text);
    }
    .menu-item.danger {
      color: var(--danger);
    }
    .menu-item.danger:hover {
      background: rgba(248, 113, 113, 0.12);
    }
    .mobile-toggle {
      display: none;
      align-items: center;
      justify-content: center;
      width: 38px;
      height: 38px;
      background: var(--surface);
      border: 1px solid var(--border-strong);
      border-radius: 8px;
      color: var(--text);
      cursor: pointer;
    }
    .mobile-toggle svg {
      width: 20px;
      height: 20px;
    }
    .mobile-drawer {
      display: none;
      border-top: 1px solid var(--border);
      background: var(--bg-elevated);
      padding: 1rem 0 1.25rem;
    }
    .mobile-links {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }
    .mobile-links a {
      font-size: 0.95rem;
      font-weight: 500;
      color: var(--text-secondary);
      padding: 0.3rem 0;
    }
    .mobile-auth-row {
      display: flex;
      gap: 0.65rem;
      padding-top: 0.35rem;
    }
    .mobile-logout {
      align-self: flex-start;
      margin-top: 0.25rem;
    }
    @media (max-width: 860px) {
      .nav-links,
      .auth-actions,
      .profile-wrap {
        display: none;
      }
      .mobile-toggle,
      .mobile-drawer {
        display: block;
      }
      .mobile-toggle {
        display: inline-flex;
      }
    }
  `]
})
export class NavbarComponent implements OnDestroy {
  readonly auth = inject(AuthService);
  readonly adminService = inject(AdminService);
  private readonly host = inject(ElementRef);
  private readonly router = inject(Router);
  private adminPollTimer: ReturnType<typeof setInterval> | null = null;

  readonly profileOpen = signal(false);
  readonly mobileOpen = signal(false);

  constructor() {
    effect(() => {
      if (this.auth.isAdmin()) {
        this.adminService.refreshPendingHostCount();
        this.startAdminPolling();
      } else {
        this.stopAdminPolling();
        this.adminService.clearPendingHostCount();
      }
    });
  }

  ngOnDestroy(): void {
    this.stopAdminPolling();
  }

  private startAdminPolling(): void {
    if (this.adminPollTimer !== null) return;
    this.adminPollTimer = setInterval(() => {
      if (this.auth.isAdmin()) {
        this.adminService.refreshPendingHostCount();
      }
    }, 30000);
  }

  private stopAdminPolling(): void {
    if (this.adminPollTimer !== null) {
      clearInterval(this.adminPollTimer);
      this.adminPollTimer = null;
    }
  }

  @HostListener('document:click', ['$event'])
  onDocumentClick(event: MouseEvent): void {
    if (!this.host.nativeElement.contains(event.target)) {
      this.profileOpen.set(false);
    }
  }

  @HostListener('document:keydown.escape')
  onEscape(): void {
    this.closeMenus();
  }

  userInitial(): string {
    const name = this.auth.currentUser()?.fullName?.trim() || 'U';
    return name.charAt(0).toUpperCase();
  }

  toggleProfile(event: MouseEvent): void {
    event.stopPropagation();
    this.profileOpen.update((v) => !v);
  }

  closeMenus(): void {
    this.profileOpen.set(false);
    this.mobileOpen.set(false);
  }

  logout(): void {
    this.closeMenus();
    this.auth.logout(true);
  }
}

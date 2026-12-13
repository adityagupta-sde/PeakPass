import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LogoComponent } from './logo.component';

@Component({
  selector: 'app-footer',
  standalone: true,
  imports: [RouterLink, LogoComponent],
  template: `
    <footer class="footer">
      <div class="container footer-inner">
        <div class="footer-brand-col">
          <a routerLink="/" aria-label="PeakPass Home">
            <app-logo [compact]="true" />
          </a>
          <p class="footer-copy">
            Curated live concerts, stand-up specials, and cultural gatherings across India.
          </p>
        </div>

        <nav class="footer-links" aria-label="Footer navigation">
          <a routerLink="/events">Explore Events</a>
          <a routerLink="/my-bookings">My Bookings</a>
        </nav>

        <p class="footer-legal">© {{ currentYear }} PeakPass. All rights reserved.</p>
      </div>
    </footer>
  `,
  styles: [`
    .footer {
      border-top: 1px solid var(--border);
      background: var(--bg-elevated);
      padding: 2.25rem 0;
    }
    .footer-inner {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 1.5rem 2.5rem;
      flex-wrap: wrap;
    }
    .footer-brand-col {
      display: flex;
      flex-direction: column;
      gap: 0.55rem;
      max-width: 40ch;
    }
    .footer-copy {
      margin: 0;
      font-size: 0.86rem;
      color: var(--muted);
    }
    .footer-links {
      display: flex;
      align-items: center;
      gap: 1.5rem;
      font-size: 0.88rem;
      font-weight: 500;
      color: var(--text-secondary);
    }
    .footer-links a:hover {
      color: var(--text);
    }
    .footer-legal {
      margin: 0;
      font-size: 0.82rem;
      color: var(--muted);
    }
    @media (max-width: 720px) {
      .footer-inner {
        flex-direction: column;
        align-items: flex-start;
      }
    }
  `]
})
export class FooterComponent {
  readonly currentYear = new Date().getFullYear();
}

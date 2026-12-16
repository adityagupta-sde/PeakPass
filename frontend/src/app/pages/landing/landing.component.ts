import { Component, OnInit, computed, inject } from '@angular/core';
import { CurrencyPipe, DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { EventService } from '../../core/services/event.service';
import { EventSummary } from '../../core/models/peakpass.models';
import {
  PEAKPASS_CATEGORIES,
  displayCategory,
  fallbackPosterPlaceholder,
  resolveEventPoster,
  resolveLocalCatalogImage
} from '../../core/data/event-catalog.util';

@Component({
  selector: 'app-landing',
  standalone: true,
  imports: [RouterLink, FormsModule, DatePipe, CurrencyPipe],
  template: `
    <section class="hero-band">
      <div class="container hero-grid">
        <div class="hero-copy">
          <span class="eyebrow">Live Entertainment &amp; Ticketing</span>
          <h1>Find Your Next Live Experience.</h1>
          <p class="hero-lead">
            Discover concerts, devotional evenings, comedy nights, and festive gatherings with live seat holds and verified checkout.
          </p>

          <form class="hero-search" (ngSubmit)="submitSearch()">
            <div class="search-input-wrap">
              <svg class="search-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
                <circle cx="11" cy="11" r="8" />
                <path stroke-linecap="round" d="M21 21l-4.35-4.35" />
              </svg>
              <input
                type="text"
                [(ngModel)]="searchTerm"
                name="searchTerm"
                placeholder="Search concerts, artists, venues, or cities..."
                aria-label="Search events" />
            </div>
            <button type="submit" class="btn btn-primary">Search</button>
            <a routerLink="/events" class="btn">Explore Events</a>
          </form>

          <div class="hero-shortcuts">
            @for (cat of categories.slice(0, 5); track cat) {
              <button type="button" class="shortcut-pill" (click)="goToCategory(cat)">
                {{ cat }}
              </button>
            }
          </div>
        </div>

        <div class="hero-feature">
          @if (spotlightEvent(); as spot) {
            <a [routerLink]="['/events', spot.id]" class="feature-card card">
              <div class="feature-media">
                <img
                  [src]="posterFor(spot)"
                  [alt]="spot.name"
                  fetchpriority="high"
                  decoding="async"
                  (error)="onPosterError($event, spot.name, spot.category)" />
                <div class="tag-strip">
                  <span class="tag-pill" [attr.data-state]="spot.bookingState">{{ spot.primaryTag }}</span>
                  @if (spot.urgencyTag) {
                    <span class="tag-pill urgency">{{ spot.urgencyTag }}</span>
                  }
                </div>
              </div>
              <div class="feature-body">
                <span class="eyebrow">{{ categoryFor(spot) }}</span>
                <h2>{{ spot.name }}</h2>
                <p class="feature-meta">
                  {{ spot.venue }}{{ spot.city ? ', ' + spot.city : '' }} · {{ spot.eventDate | date: 'EEE, MMM d, y · HH:mm' }}
                </p>
                <div class="feature-foot">
                  <div>
                    <span class="mono feature-price">
                      @if (spot.isFallback || spot.isCached) {
                        Syncing Price
                      } @else if (spot.startingPrice !== null) {
                        From {{ spot.startingPrice | currency: 'INR' : 'symbol' : '1.0-0' }}
                      } @else {
                        Pricing TBA
                      }
                    </span>
                    <div class="mono avail-sub">{{ availabilitySummary(spot) }}</div>
                  </div>
                  <span class="btn btn-primary btn-sm">
                    {{ spot.bookable ? 'Book Tickets' : 'View Event' }}
                  </span>
                </div>
              </div>
            </a>
          } @else {
            <div class="feature-card card">
              <div class="feature-media">
                <img src="/images/events/peakpass-live.webp" alt="Live concert stage" />
                <div class="tag-strip">
                  <span class="tag-pill">PEAKPASS</span>
                </div>
              </div>
              <div class="feature-body">
                <span class="eyebrow">Live Events</span>
                <h2>Upcoming Performances</h2>
                <p class="feature-meta">Browse upcoming published events across venues in India.</p>
                <div class="feature-foot">
                  <span class="mono feature-price">Verified Tickets</span>
                  <a routerLink="/events" class="btn btn-primary btn-sm">Explore Events</a>
                </div>
              </div>
            </div>
          }
        </div>
      </div>
    </section>

    <section id="categories" class="section-band">
      <div class="container">
        <div class="section-header">
          <div>
            <span class="eyebrow">Browse by Category</span>
            <h2>Explore Categories</h2>
          </div>
          <a routerLink="/events" class="section-link">All events →</a>
        </div>

        <div class="category-grid">
          @for (cat of categories; track cat) {
            <button type="button" class="category-tile card" (click)="goToCategory(cat)">
              <span class="cat-dot" aria-hidden="true"></span>
              <span class="cat-name">{{ cat }}</span>
            </button>
          }
        </div>
      </div>
    </section>

    <section class="section-band">
      <div class="container">
        <div class="section-header">
          <div>
            <span class="eyebrow">Upcoming Schedule</span>
            <h2>Published Events</h2>
          </div>
          <a routerLink="/events" class="section-link">View all events →</a>
        </div>

        @if (syncError() && !liveLoaded()) {
          <div class="alert sync-notice">
            <span>Server is waking up ({{ syncError() }}). Showing local event catalog until live data responds.</span>
            <button type="button" class="btn btn-sm" (click)="retrySync()">Retry Sync</button>
          </div>
        } @else if (syncing() && !liveLoaded()) {
          <div class="sync-strip mono">
            Connecting to booking server for live ticket pricing &amp; seat availability…
          </div>
        }

        @if (upcomingEvents().length === 0) {
          <div class="card empty-box">
            <p class="empty-title">No upcoming events are currently scheduled.</p>
            <p class="muted">Check Explore Events for full schedule history or apply to host an event.</p>
          </div>
        } @else {
          <div class="event-grid">
            @for (event of upcomingEvents(); track event.id) {
              <article class="card event-card">
                <a [routerLink]="['/events', event.id]" class="poster-wrap">
                  <img
                    [src]="posterFor(event)"
                    [alt]="event.name"
                    decoding="async"
                    (error)="onPosterError($event, event.name, event.category)" />
                  <div class="tag-strip">
                    <span class="tag-pill" [attr.data-state]="event.bookingState">{{ event.primaryTag }}</span>
                    @if (event.urgencyTag) {
                      <span class="tag-pill urgency">{{ event.urgencyTag }}</span>
                    }
                  </div>
                </a>
                <div class="event-body">
                  <div class="meta-top">
                    <span class="category-label">{{ categoryFor(event) }}</span>
                    <span class="mono date-text">{{ event.eventDate | date: 'MMM d, y · HH:mm' }}</span>
                  </div>
                  <h3>
                    <a [routerLink]="['/events', event.id]">{{ event.name }}</a>
                  </h3>
                  <p class="venue">{{ event.venue }}{{ event.city ? ', ' + event.city : '' }}</p>
                  <div class="card-foot">
                    <span class="mono price">
                      @if (event.isFallback || event.isCached) {
                        Syncing Price
                      } @else if (event.startingPrice !== null) {
                        From {{ event.startingPrice | currency: 'INR' : 'symbol' : '1.0-0' }}
                      } @else {
                        Pricing TBA
                      }
                    </span>
                    <a [routerLink]="['/events', event.id]" class="btn btn-primary btn-sm">
                      {{ event.bookable ? 'Book Tickets' : 'View Details' }}
                    </a>
                  </div>
                  <div class="card-availability mono" [class.warn]="event.bookingState === 'SOLD_OUT' || !!event.urgencyTag">
                    @if (event.bookingState === 'COMING_SOON' && event.bookingOpensAt) {
                      Booking starts on {{ event.bookingOpensAt | date: 'MMM d, y' }}
                    } @else {
                      {{ availabilitySummary(event) }}
                    }
                  </div>
                </div>
              </article>
            }
          </div>
        }
      </div>
    </section>
  `,
  styles: [`
    .hero-band {
      padding: 2.5rem 0 2.75rem;
      background: var(--bg-elevated);
      border-bottom: 1px solid var(--border);
    }
    .hero-grid {
      display: grid;
      grid-template-columns: 1.3fr 1fr;
      gap: 2.25rem;
      align-items: center;
    }
    .hero-copy h1 {
      font-size: clamp(1.9rem, 3.4vw, 2.85rem);
      line-height: 1.12;
      margin: 0.65rem 0 0.9rem;
    }
    .hero-lead {
      color: var(--text-secondary);
      font-size: 1rem;
      max-width: 54ch;
      margin: 0 0 1.5rem;
    }
    .hero-search {
      display: flex;
      gap: 0.6rem;
      flex-wrap: wrap;
      margin-bottom: 1.1rem;
    }
    .search-input-wrap {
      flex: 1 1 250px;
      position: relative;
      display: flex;
      align-items: center;
    }
    .search-icon {
      position: absolute;
      left: 0.85rem;
      width: 17px;
      height: 17px;
      color: var(--muted);
      pointer-events: none;
    }
    .hero-search input {
      width: 100%;
      padding: 0.7rem 0.9rem 0.7rem 2.5rem;
      background: var(--surface);
      border: 1px solid var(--border-strong);
      border-radius: 8px;
      color: var(--text);
      font-family: var(--font-sans);
      font-size: 0.94rem;
    }
    .hero-search input:focus {
      outline: none;
      border-color: var(--accent-bright);
    }
    .hero-shortcuts {
      display: flex;
      flex-wrap: wrap;
      gap: 0.45rem;
    }
    .shortcut-pill {
      padding: 0.34rem 0.8rem;
      background: rgba(255, 255, 255, 0.03);
      border: 1px solid var(--border);
      border-radius: 6px;
      color: var(--text-secondary);
      font-family: var(--font-sans);
      font-size: 0.8rem;
      font-weight: 500;
      cursor: pointer;
    }
    .shortcut-pill:hover {
      border-color: var(--accent-bright);
      color: var(--text);
    }
    .feature-card {
      display: flex;
      flex-direction: column;
      overflow: hidden;
      border-color: var(--border-strong);
    }
    .feature-media {
      position: relative;
      aspect-ratio: 16 / 10;
      overflow: hidden;
      background: var(--bg);
    }
    .feature-media img {
      width: 100%;
      height: 100%;
      object-fit: cover;
      object-position: center 22%;
      display: block;
    }
    .tag-strip {
      position: absolute;
      top: 0.75rem;
      left: 0.75rem;
      right: 0.75rem;
      display: flex;
      justify-content: space-between;
      gap: 0.4rem;
      flex-wrap: wrap;
      pointer-events: none;
    }
    .tag-pill {
      padding: 0.22rem 0.58rem;
      border-radius: 4px;
      background: var(--tag-bg);
      border: 1px solid var(--border);
      color: var(--text);
      font-family: var(--font-mono);
      font-size: 0.67rem;
      font-weight: 600;
      letter-spacing: 0.06em;
      text-transform: uppercase;
    }
    .tag-pill[data-state="BOOKING_OPEN"] {
      border-color: var(--ok-border);
      color: var(--ok-text);
    }
    .tag-pill[data-state="COMING_SOON"] {
      border-color: var(--border-strong);
      color: var(--text-secondary);
    }
    .tag-pill[data-state="SOLD_OUT"],
    .tag-pill[data-state="PAST"] {
      border-color: var(--err-border);
      color: var(--err-text);
    }
    .tag-pill.urgency {
      border-color: var(--warn-border);
      color: var(--warn-text);
    }
    .feature-body {
      padding: 1.15rem 1.3rem;
    }
    .feature-body h2 {
      font-size: 1.35rem;
      margin: 0.3rem 0;
    }
    .feature-meta {
      margin: 0 0 1rem;
      font-size: 0.86rem;
      color: var(--text-secondary);
    }
    .feature-foot {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding-top: 0.85rem;
      border-top: 1px solid var(--border);
      gap: 1rem;
    }
    .feature-price {
      font-size: 0.96rem;
      font-weight: 600;
    }
    .avail-sub {
      font-size: 0.76rem;
      color: var(--muted);
      margin-top: 0.15rem;
    }
    .section-band {
      padding: 2.5rem 0 0.5rem;
    }
    .section-band:last-of-type {
      padding-bottom: 4rem;
    }
    .section-header {
      display: flex;
      justify-content: space-between;
      align-items: flex-end;
      gap: 1rem;
      flex-wrap: wrap;
      margin-bottom: 1.2rem;
    }
    .section-header h2 {
      margin: 0.2rem 0 0;
      font-size: 1.5rem;
    }
    .section-link {
      font-size: 0.88rem;
      font-weight: 600;
      color: var(--accent-bright);
    }
    .category-grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(175px, 1fr));
      gap: 0.75rem;
    }
    .category-tile {
      display: flex;
      align-items: center;
      gap: 0.6rem;
      padding: 0.82rem 1rem;
      text-align: left;
      cursor: pointer;
      color: var(--text);
      font-family: var(--font-sans);
      font-size: 0.88rem;
      font-weight: 600;
    }
    .category-tile:hover {
      border-color: var(--accent-bright);
      background: var(--surface-hover);
    }
    .cat-dot {
      width: 7px;
      height: 7px;
      border-radius: 999px;
      background: var(--accent);
      flex-shrink: 0;
    }
    .meta-top {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 0.5rem;
      margin-bottom: 0.45rem;
    }
    .card-availability {
      margin-top: 0.65rem;
      padding-top: 0.55rem;
      border-top: 1px dashed var(--border);
      font-size: 0.78rem;
      color: var(--text-secondary);
    }
    .card-availability.warn {
      color: var(--warn-text);
    }
    .sync-strip {
      font-size: 0.78rem;
      color: var(--text-secondary);
      margin-bottom: 1rem;
    }
    .sync-notice {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 0.75rem;
      flex-wrap: wrap;
      margin-bottom: 1.1rem;
    }
    .empty-box {
      padding: 2rem;
      text-align: center;
    }
    .empty-title {
      font-family: var(--font-heading);
      font-size: 1.1rem;
      margin: 0 0 0.35rem;
    }
    @media (max-width: 960px) {
      .hero-grid { grid-template-columns: 1fr; }
    }
  `]
})
export class LandingComponent implements OnInit {
  private readonly eventService = inject(EventService);
  private readonly router = inject(Router);

  readonly categories = PEAKPASS_CATEGORIES;
  readonly rawEvents = this.eventService.events;
  readonly syncing = this.eventService.syncing;
  readonly liveLoaded = this.eventService.liveLoaded;
  readonly syncError = this.eventService.syncError;
  searchTerm = '';

  readonly upcomingEvents = computed(() =>
    this.rawEvents().filter(
      (e) => e.status === 'ACTIVE' && e.bookingState !== 'PAST' && e.bookingState !== 'CANCELLED'
    )
  );

  readonly spotlightEvent = computed(() => {
    const upcoming = this.upcomingEvents();
    return (
      upcoming.find((e) => e.featured && e.bookable) ??
      upcoming.find((e) => e.bookable) ??
      upcoming.find((e) => e.featured) ??
      upcoming[0] ??
      null
    );
  });

  ngOnInit(): void {
    this.eventService.ensureEventsLoaded().subscribe({ error: () => {} });
  }

  retrySync(): void {
    this.eventService.ensureEventsLoaded(true).subscribe({ error: () => {} });
  }

  submitSearch(): void {
    this.router.navigate(['/events'], {
      queryParams: this.searchTerm.trim() ? { search: this.searchTerm.trim() } : {}
    });
  }

  goToCategory(category: string): void {
    this.router.navigate(['/events'], { queryParams: { category } });
  }

  posterFor(event: EventSummary): string {
    return resolveEventPoster(event.name, event.category, event.bannerUrl);
  }

  categoryFor(event: EventSummary): string {
    return displayCategory(event);
  }

  availabilitySummary(event: EventSummary): string {
    if (event.isFallback || event.isCached) {
      return 'Checking live availability…';
    }
    if (event.totalCapacity <= 0) {
      return 'Tickets TBA';
    }
    if (event.availableTickets <= 0) {
      return `0 / ${event.totalCapacity} tickets left · Sold Out`;
    }
    if (event.urgencyTag && event.urgencyTag.startsWith('ONLY ')) {
      return `Only ${event.availableTickets} tickets left (${event.availableTickets} / ${event.totalCapacity})`;
    }
    return `${event.availableTickets} / ${event.totalCapacity} tickets left`;
  }

  onPosterError(event: Event, name: string, category?: string | null): void {
    const img = event.target as HTMLImageElement;
    if (img.dataset['fallbackApplied'] === '2') {
      return;
    }
    if (img.dataset['fallbackApplied'] !== '1') {
      const localFallback = resolveLocalCatalogImage(name, category);
      if (localFallback && !img.src.endsWith(localFallback)) {
        img.dataset['fallbackApplied'] = '1';
        img.src = localFallback;
        return;
      }
    }
    img.dataset['fallbackApplied'] = '2';
    img.src = fallbackPosterPlaceholder();
  }
}

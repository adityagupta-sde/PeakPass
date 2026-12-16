import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { CurrencyPipe, DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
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
  selector: 'app-events',
  standalone: true,
  imports: [RouterLink, FormsModule, DatePipe, CurrencyPipe],
  template: `
    <section class="page-shell">
      <div class="container">
        <div class="page-header">
          <div>
            <span class="eyebrow">Event Discovery</span>
            <h1>Explore Events</h1>
            <p class="muted subtitle">
              Browse all published concerts, live performances, comedy nights, and seasonal gatherings.
            </p>
          </div>
        </div>

        <form class="filter-panel card" (ngSubmit)="applyFilters()">
          <div class="filter-search">
            <svg class="search-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
              <circle cx="11" cy="11" r="8" />
              <path stroke-linecap="round" d="M21 21l-4.35-4.35" />
            </svg>
            <input
              type="text"
              [(ngModel)]="search"
              name="search"
              placeholder="Search by event name, venue, or city..."
              aria-label="Search events" />
          </div>

          <select [(ngModel)]="category" name="category" aria-label="Filter by category">
            <option value="">All Categories</option>
            @for (c of categories; track c) {
              <option [value]="c">{{ c }}</option>
            }
          </select>

          <button type="submit" class="btn btn-primary">Apply</button>
          @if (search || category) {
            <button type="button" class="btn" (click)="clearFilters()">Reset</button>
          }
        </form>

        <div class="cat-pills">
          <button
            type="button"
            class="cat-pill"
            [class.active]="category === ''"
            (click)="selectCategory('')">
            All
          </button>
          @for (c of categories; track c) {
            <button
              type="button"
              class="cat-pill"
              [class.active]="category === c"
              (click)="selectCategory(c)">
              {{ c }}
            </button>
          }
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

        @if (upcomingEvents().length > 0) {
            <div class="block-head">
              <h2>Upcoming Events</h2>
              <span class="mono count-chip">{{ upcomingEvents().length }} upcoming</span>
            </div>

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
                    <div class="meta-row">
                      <span class="category-label">{{ categoryFor(event) }}</span>
                      <span class="mono date-text">{{ event.eventDate | date: 'EEE, MMM d, y · HH:mm' }}</span>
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
                          Tickets TBA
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

          @if (pastEvents().length > 0) {
            <div class="block-head" style="margin-top: 2.75rem;">
              <h2>Past Events</h2>
              <span class="mono count-chip">{{ pastEvents().length }} past</span>
            </div>

            <div class="event-grid">
              @for (event of pastEvents(); track event.id) {
                <article class="card event-card past-card">
                  <a [routerLink]="['/events', event.id]" class="poster-wrap">
                    <img
                      [src]="posterFor(event)"
                      [alt]="event.name"
                      decoding="async"
                      (error)="onPosterError($event, event.name, event.category)" />
                    <div class="tag-strip">
                      <span class="tag-pill" [attr.data-state]="event.bookingState">{{ event.primaryTag }}</span>
                    </div>
                  </a>
                  <div class="event-body">
                    <div class="meta-row">
                      <span class="category-label">{{ categoryFor(event) }}</span>
                      <span class="mono date-text">{{ event.eventDate | date: 'EEE, MMM d, y · HH:mm' }}</span>
                    </div>
                    <h3>
                      <a [routerLink]="['/events', event.id]">{{ event.name }}</a>
                    </h3>
                    <p class="venue">{{ event.venue }}{{ event.city ? ', ' + event.city : '' }}</p>
                    <div class="card-foot">
                      <span class="mono muted">Booking Closed</span>
                      <a [routerLink]="['/events', event.id]" class="btn btn-sm">View Details</a>
                    </div>
                  </div>
                </article>
              }
            </div>
          }

          @if (upcomingEvents().length === 0 && pastEvents().length === 0) {
            <div class="card empty">
              <h3>No events matched your filters</h3>
              <p class="muted">Try another search keyword or reset the category filter.</p>
              <button type="button" class="btn btn-primary" (click)="clearFilters()">Show All Events</button>
            </div>
          }
      </div>
    </section>
  `,
  styles: [`
    .page-header h1 {
      font-size: clamp(1.75rem, 2.8vw, 2.3rem);
      margin: 0.25rem 0 0.35rem;
    }
    .subtitle {
      margin: 0 0 1.35rem;
      font-size: 0.95rem;
    }
    .filter-panel {
      display: flex;
      gap: 0.75rem;
      padding: 0.9rem;
      margin-bottom: 1rem;
      flex-wrap: wrap;
      align-items: center;
    }
    .filter-search {
      flex: 1 1 280px;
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
    .filter-panel input,
    .filter-panel select {
      padding: 0.62rem 0.85rem;
      border: 1px solid var(--border-strong);
      background: var(--input-bg);
      color: var(--text);
      border-radius: 8px;
      font-family: var(--font-sans);
      font-size: 0.9rem;
    }
    .filter-panel input {
      width: 100%;
      padding-left: 2.45rem;
    }
    .filter-panel select {
      flex: 0 1 220px;
    }
    .cat-pills {
      display: flex;
      gap: 0.45rem;
      flex-wrap: wrap;
      margin-bottom: 1.75rem;
    }
    .cat-pill {
      padding: 0.38rem 0.82rem;
      border-radius: 6px;
      border: 1px solid var(--border);
      background: var(--surface);
      color: var(--text-secondary);
      font-family: var(--font-sans);
      font-size: 0.82rem;
      font-weight: 500;
      cursor: pointer;
    }
    .cat-pill.active,
    .cat-pill:hover {
      background: var(--accent);
      border-color: var(--accent);
      color: var(--on-accent);
    }
    .block-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 1.1rem;
    }
    .block-head h2 { margin: 0; font-size: 1.35rem; }
    .count-chip {
      font-size: 0.76rem;
      color: var(--text-secondary);
      border: 1px solid var(--border);
      padding: 0.22rem 0.55rem;
      border-radius: 5px;
    }
    .tag-strip {
      position: absolute;
      top: 0.7rem;
      left: 0.7rem;
      right: 0.7rem;
      display: flex;
      justify-content: space-between;
      gap: 0.4rem;
      flex-wrap: wrap;
      pointer-events: none;
    }
    .tag-pill {
      padding: 0.2rem 0.55rem;
      border-radius: 4px;
      background: var(--tag-bg);
      border: 1px solid var(--border);
      color: var(--text);
      font-family: var(--font-mono);
      font-size: 0.66rem;
      font-weight: 600;
      letter-spacing: 0.05em;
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
    .meta-row {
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
    .past-card {
      opacity: 0.78;
    }
    .empty {
      padding: 2.5rem;
      text-align: center;
    }
    .empty h3 { margin-bottom: 0.4rem; }
    .empty p { margin: 0 0 1.25rem; }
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
  `]
})
export class EventsComponent implements OnInit {
  private readonly eventService = inject(EventService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly categories = PEAKPASS_CATEGORIES;
  readonly rawEvents = this.eventService.events;
  readonly syncing = this.eventService.syncing;
  readonly liveLoaded = this.eventService.liveLoaded;
  readonly syncError = this.eventService.syncError;

  search = '';
  category = '';
  private readonly activeSearch = signal('');
  private readonly activeCategory = signal('');

  readonly filteredEvents = computed(() => {
    const q = this.activeSearch().trim().toLowerCase();
    const cat = this.activeCategory().trim().toLowerCase();
    return this.rawEvents().filter((e) => {
      if (e.status !== 'ACTIVE') return false;
      const matchesCat =
        !cat ||
        displayCategory(e).toLowerCase() === cat ||
        (e.category ?? '').toLowerCase() === cat;
      const matchesSearch =
        !q ||
        e.name.toLowerCase().includes(q) ||
        e.venue.toLowerCase().includes(q) ||
        (e.city ?? '').toLowerCase().includes(q) ||
        (e.description ?? '').toLowerCase().includes(q);
      return matchesCat && matchesSearch;
    });
  });

  readonly upcomingEvents = computed(() =>
    this.filteredEvents().filter(
      (e) => e.bookingState !== 'PAST' && e.bookingState !== 'CANCELLED'
    )
  );

  readonly pastEvents = computed(() =>
    this.filteredEvents().filter(
      (e) => e.bookingState === 'PAST' || e.bookingState === 'CANCELLED'
    )
  );

  ngOnInit(): void {
    this.eventService.ensureEventsLoaded().subscribe({ error: () => {} });
    this.route.queryParamMap.subscribe((params) => {
      this.search = params.get('search') ?? '';
      this.category = params.get('category') ?? '';
      this.activeSearch.set(this.search);
      this.activeCategory.set(this.category);
    });
  }

  retrySync(): void {
    this.eventService.ensureEventsLoaded(true).subscribe({ error: () => {} });
  }

  selectCategory(cat: string): void {
    this.category = cat;
    this.applyFilters();
  }

  applyFilters(): void {
    const queryParams: Record<string, string> = {};
    if (this.search.trim()) queryParams['search'] = this.search.trim();
    if (this.category.trim()) queryParams['category'] = this.category.trim();
    this.router.navigate(['/events'], { queryParams });
  }

  clearFilters(): void {
    this.search = '';
    this.category = '';
    this.router.navigate(['/events']);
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

import { Injectable, inject, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Observable, catchError, finalize, of, retry, shareReplay, switchMap, tap, throwError, timer } from 'rxjs';
import { environment } from '../../../environments/environment';
import { EventDetails, EventSummary, InventoryAvailability, TicketType } from '../models/peakpass.models';
import {
  createFallbackEvents,
  hydrateCachedEvents,
  serializeEventsForCache
} from '../data/event-catalog.util';
import { extractErrorMessage } from '../utils/error.util';

const EVENTS_CACHE_KEY = 'peakpass_events_cache_v1';
const EVENTS_SYNC_FRESHNESS_MS = 10_000;

@Injectable({ providedIn: 'root' })
export class EventService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.apiBaseUrl;

  private initialSource: 'fallback' | 'cache' | 'live' = 'fallback';
  private inFlightEvents$: Observable<EventSummary[]> | null = null;
  private lastSyncedAt = 0;

  readonly events = signal<EventSummary[]>(this.loadInitialEvents());
  readonly syncing = signal(false);
  readonly liveLoaded = signal(false);
  readonly syncError = signal<string | null>(null);
  readonly dataSource = signal<'fallback' | 'cache' | 'live'>(this.initialSource);

  warmUpEvents(): void {
    this.ensureEventsLoaded(false).subscribe({ error: () => {} });
  }

  ensureEventsLoaded(force = false): Observable<EventSummary[]> {
    if (!force && this.liveLoaded() && Date.now() - this.lastSyncedAt < EVENTS_SYNC_FRESHNESS_MS) {
      return of(this.events());
    }
    if (!force && this.inFlightEvents$) {
      return this.inFlightEvents$;
    }

    this.syncing.set(true);
    this.syncError.set(null);

    const request$ = this.http.get<EventSummary[]>(`${this.baseUrl}/events`).pipe(
      retry({
        count: 1,
        delay: (err: unknown) => (this.isTransientWakeupError(err) ? timer(3500) : throwError(() => err))
      }),
      tap((liveList) => {
        if (Array.isArray(liveList) && liveList.length > 0) {
          this.events.set(liveList);
          this.writeCache(liveList);
        }
        this.liveLoaded.set(true);
        this.dataSource.set('live');
        this.syncError.set(null);
        this.lastSyncedAt = Date.now();
      }),
      catchError((err: unknown) => {
        this.syncError.set(extractErrorMessage(err));
        return throwError(() => err);
      }),
      finalize(() => {
        this.syncing.set(false);
        this.inFlightEvents$ = null;
      }),
      shareReplay(1)
    );

    this.inFlightEvents$ = request$;
    return request$;
  }

  invalidateCache(): void {
    this.lastSyncedAt = 0;
    this.liveLoaded.set(false);
  }

  findPreviewEvent(eventId: number): EventSummary | null {
    const fromCurrent = this.events().find((ev) => ev.id === eventId);
    if (fromCurrent) return fromCurrent;
    return createFallbackEvents().find((ev) => ev.id === eventId) ?? null;
  }

  resolveEventDetailsWithWakeup(eventId: number): Observable<EventDetails> {
    if (eventId > 0) {
      return this.getEventDetailsWithRetry(eventId);
    }

    const fallback = createFallbackEvents().find((ev) => ev.id === eventId);
    if (!fallback) {
      return throwError(() => new Error('Event could not be found.'));
    }

    const targetName = fallback.name.trim().toLowerCase();
    return this.ensureEventsLoaded(false).pipe(
      switchMap((liveList) => {
        const matched =
          liveList.find((ev) => ev.name.trim().toLowerCase() === targetName) ??
          liveList.find((ev) => ev.name.toLowerCase().includes(targetName.split(' ')[0]));
        if (!matched || matched.id <= 0) {
          return throwError(() => new Error('Live event details are not available yet.'));
        }
        return this.getEventDetailsWithRetry(matched.id);
      })
    );
  }

  getEvents(search?: string, category?: string) {
    let params = new HttpParams();
    if (search?.trim()) params = params.set('search', search.trim());
    if (category?.trim()) params = params.set('category', category.trim());
    return this.http.get<EventSummary[]>(`${this.baseUrl}/events`, { params });
  }

  getEventDetails(eventId: number) {
    return this.http.get<EventDetails>(`${this.baseUrl}/events/${eventId}`);
  }

  getEventAvailability(eventId: number) {
    return this.http.get<InventoryAvailability[]>(`${this.baseUrl}/events/${eventId}/availability`);
  }

  getTicketTypes() {
    return this.http.get<TicketType[]>(`${this.baseUrl}/ticket-types`);
  }

  private getEventDetailsWithRetry(eventId: number): Observable<EventDetails> {
    return this.getEventDetails(eventId).pipe(
      retry({
        count: 1,
        delay: (err: unknown) => (this.isTransientWakeupError(err) ? timer(3500) : throwError(() => err))
      })
    );
  }

  private isTransientWakeupError(err: unknown): boolean {
    if (err instanceof HttpErrorResponse) {
      return err.status === 0 || err.status === 502 || err.status === 503 || err.status === 504;
    }
    return false;
  }

  private loadInitialEvents(): EventSummary[] {
    try {
      const stored = localStorage.getItem(EVENTS_CACHE_KEY);
      if (stored) {
        const parsed = hydrateCachedEvents(JSON.parse(stored));
        if (parsed) {
          this.initialSource = 'cache';
          return parsed;
        }
      }
    } catch {
      // Ignore storage failures or malformed cache and fall back cleanly.
    }
    this.initialSource = 'fallback';
    return createFallbackEvents();
  }

  private writeCache(list: EventSummary[]): void {
    try {
      const sanitized = serializeEventsForCache(list);
      if (sanitized.length > 0) {
        localStorage.setItem(EVENTS_CACHE_KEY, JSON.stringify(sanitized));
      }
    } catch {
      // Ignore storage quota / privacy mode failures.
    }
  }
}

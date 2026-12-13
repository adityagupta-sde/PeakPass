import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { environment } from '../../../environments/environment';
import { EventDetails, EventSummary, InventoryAvailability, TicketType } from '../models/peakpass.models';

@Injectable({ providedIn: 'root' })
export class EventService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.apiBaseUrl;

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
}

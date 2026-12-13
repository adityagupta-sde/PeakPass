import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { catchError, map, of, switchMap, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  AdminBookingDetail,
  HostApplicationResponse,
  HostDashboardResponse,
  HostEventSummary,
  HostOnboardingResponse,
  InventoryAvailability
} from '../models/peakpass.models';
import { AuthService } from './auth.service';

export interface HostTicketTierPayload {
  ticketTypeId?: number;
  ticketTypeName: string;
  description?: string;
  price: number;
  quantity: number;
}

export interface UpsertHostEventPayload {
  name: string;
  description?: string;
  venue: string;
  city: string;
  eventDate: string;
  bookingOpensAt?: string | null;
  category: string;
  bannerUrl?: string;
  submitForApproval: boolean;
  ticketTiers?: HostTicketTierPayload[];
}

@Injectable({ providedIn: 'root' })
export class HostService {
  private readonly http = inject(HttpClient);
  private readonly authService = inject(AuthService);
  private readonly baseUrl = environment.apiBaseUrl;

  submitApplication(payload: {
    organizerName: string;
    organizationName: string;
    contactEmail: string;
    contactPhone: string;
    websiteOrSocial?: string;
    logoUrl?: string;
    bio?: string;
  }) {
    return this.http
      .post<HostOnboardingResponse | HostApplicationResponse>(`${this.baseUrl}/host-applications`, payload)
      .pipe(
        switchMap((res) => {
          const onboarding = res as Partial<HostOnboardingResponse> | null;
          if (onboarding?.auth && this.authService.applySession(onboarding.auth)) {
            return of(onboarding as HostOnboardingResponse);
          }
          const app = onboarding?.application ?? (res as HostApplicationResponse);
          if (app && app.status !== 'APPROVED') {
            return of({ auth: null, application: app } satisfies HostOnboardingResponse);
          }
          return this.authService.refreshSession().pipe(
            map((refreshed) => ({ auth: refreshed, application: app } satisfies HostOnboardingResponse)),
            catchError(() =>
              throwError(() => new Error('Host access was updated. Please log in again to continue.'))
            )
          );
        })
      );
  }

  getMyApplications() {
    return this.http.get<HostApplicationResponse[]>(`${this.baseUrl}/host-applications/me`);
  }

  getDashboard() {
    return this.http.get<HostDashboardResponse>(`${this.baseUrl}/host/dashboard`);
  }

  getMyEvents() {
    return this.http.get<HostEventSummary[]>(`${this.baseUrl}/host/events`);
  }

  createEvent(payload: UpsertHostEventPayload) {
    return this.http.post<HostEventSummary>(`${this.baseUrl}/host/events`, payload);
  }

  updateEvent(eventId: number, payload: UpsertHostEventPayload) {
    return this.http.put<HostEventSummary>(`${this.baseUrl}/host/events/${eventId}`, payload);
  }

  submitEventForApproval(eventId: number) {
    return this.http.post<HostEventSummary>(`${this.baseUrl}/host/events/${eventId}/submit`, {});
  }

  upsertTicketTier(
    eventId: number,
    payload: {
      ticketTypeId?: number;
      ticketTypeName?: string;
      description?: string;
      price: number;
      quantity: number;
    }
  ) {
    return this.http.post<InventoryAvailability>(`${this.baseUrl}/host/events/${eventId}/ticket-tiers`, payload);
  }

  cancelEvent(eventId: number) {
    return this.http.post<HostEventSummary>(`${this.baseUrl}/host/events/${eventId}/cancel`, {});
  }

  getHostBookings(eventId?: number) {
    let params = new HttpParams();
    if (eventId != null) params = params.set('eventId', eventId);
    return this.http.get<AdminBookingDetail[]>(`${this.baseUrl}/host/bookings`, { params });
  }
}

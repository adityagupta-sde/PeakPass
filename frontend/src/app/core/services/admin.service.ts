import { Injectable, inject, signal } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  AdminBookingDetail,
  AdminEventResponse,
  AdminOverviewResponse,
  AdminPaymentRecord,
  BookingResponse,
  BookingStatus,
  EventSummary,
  HostApplicationResponse,
  HostApplicationStatus,
  InventoryAvailability,
  PaymentStatus,
  RedisAvailability,
  ReservationResponse,
  TicketType,
  UserResponse,
  UserRole
} from '../models/peakpass.models';

@Injectable({ providedIn: 'root' })
export class AdminService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.apiBaseUrl;
  readonly pendingHostCount = signal(0);

  refreshPendingHostCount(): void {
    this.http
      .get<{ pendingCount: number }>(`${this.baseUrl}/admin/host-applications/pending-count`)
      .subscribe({
        next: (res) => this.pendingHostCount.set(Math.max(0, Number(res?.pendingCount ?? 0))),
        error: () => {
          // Keep navbar resilient if background poll encounters a transient error
        }
      });
  }

  clearPendingHostCount(): void {
    this.pendingHostCount.set(0);
  }

  getOverview() {
    return this.http.get<AdminOverviewResponse>(`${this.baseUrl}/admin/overview`).pipe(
      tap((ov) => this.pendingHostCount.set(Math.max(0, Number(ov.pendingHostApplications ?? 0))))
    );
  }

  getUsers(role?: UserRole) {
    let params = new HttpParams();
    if (role) params = params.set('role', role);
    return this.http.get<UserResponse[]>(`${this.baseUrl}/admin/users`, { params });
  }

  setUserActive(userId: number, value: boolean) {
    return this.http.patch<UserResponse>(`${this.baseUrl}/admin/users/${userId}/status`, { value });
  }

  getHostProfiles(status?: HostApplicationStatus) {
    let params = new HttpParams();
    if (status) params = params.set('status', status);
    return this.http.get<HostApplicationResponse[]>(`${this.baseUrl}/admin/host-applications`, { params });
  }

  approveHostApplication(applicationId: number) {
    return this.http
      .post<HostApplicationResponse>(`${this.baseUrl}/admin/host-applications/${applicationId}/approve`, {})
      .pipe(tap(() => this.refreshPendingHostCount()));
  }

  rejectHostApplication(applicationId: number, reason: string) {
    return this.http
      .post<HostApplicationResponse>(`${this.baseUrl}/admin/host-applications/${applicationId}/reject`, { reason })
      .pipe(tap(() => this.refreshPendingHostCount()));
  }

  getAllEvents() {
    return this.http.get<AdminEventResponse[]>(`${this.baseUrl}/admin/events`);
  }

  editEvent(
    eventId: number,
    payload: {
      name: string;
      description?: string;
      venue: string;
      city?: string;
      eventDate: string;
      bookingOpensAt?: string | null;
      category?: string;
      bannerUrl?: string;
      featured?: boolean;
    }
  ) {
    return this.http.put<AdminEventResponse>(`${this.baseUrl}/admin/events/${eventId}`, payload);
  }

  removeEvent(eventId: number) {
    return this.http.delete<void>(`${this.baseUrl}/admin/events/${eventId}`);
  }

  approveEvent(eventId: number) {
    return this.http.post<AdminEventResponse>(`${this.baseUrl}/admin/events/${eventId}/approve`, {});
  }

  publishEvent(eventId: number) {
    return this.http.post<AdminEventResponse>(`${this.baseUrl}/admin/events/${eventId}/publish`, {});
  }

  unpublishEvent(eventId: number) {
    return this.http.post<AdminEventResponse>(`${this.baseUrl}/admin/events/${eventId}/unpublish`, {});
  }

  rejectEvent(eventId: number, reason: string) {
    return this.http.post<AdminEventResponse>(`${this.baseUrl}/admin/events/${eventId}/reject`, { reason });
  }

  setEventFeatured(eventId: number, value: boolean) {
    return this.http.patch<AdminEventResponse>(`${this.baseUrl}/admin/events/${eventId}/featured`, { value });
  }

  createEvent(payload: {
    name: string;
    description?: string;
    venue: string;
    city?: string;
    eventDate: string;
    category?: string;
    bannerUrl?: string;
    featured?: boolean;
  }) {
    return this.http.post<EventSummary>(`${this.baseUrl}/events`, payload);
  }

  getAllTicketTypes() {
    return this.http.get<TicketType[]>(`${this.baseUrl}/admin/ticket-types`);
  }

  createTicketType(payload: { name: string; description?: string }) {
    return this.http.post<TicketType>(`${this.baseUrl}/ticket-types`, payload);
  }

  setTicketTypeActive(ticketTypeId: number, value: boolean) {
    return this.http.patch<TicketType>(`${this.baseUrl}/admin/ticket-types/${ticketTypeId}/status`, { value });
  }

  addInventory(payload: { eventId: number; ticketTypeId: number; price: number; quantity: number }) {
    return this.http.post<InventoryAvailability>(`${this.baseUrl}/inventories`, payload);
  }

  initializeRedisInventory(payload: { eventId: number; ticketTypeId: number; forceReconcile: boolean }) {
    return this.http.post<RedisAvailability>(`${this.baseUrl}/bookings/v3/inventory/initialize`, payload);
  }

  getAllBookings() {
    return this.http.get<BookingResponse[]>(`${this.baseUrl}/admin/bookings`);
  }

  getDetailedBookings(filters?: { search?: string; status?: BookingStatus | ''; eventId?: number }) {
    let params = new HttpParams();
    if (filters?.search?.trim()) params = params.set('search', filters.search.trim());
    if (filters?.status) params = params.set('status', filters.status);
    if (filters?.eventId != null) params = params.set('eventId', filters.eventId);
    return this.http.get<AdminBookingDetail[]>(`${this.baseUrl}/admin/bookings/detailed`, { params });
  }

  getPayments(status?: PaymentStatus | '') {
    let params = new HttpParams();
    if (status) params = params.set('status', status);
    return this.http.get<AdminPaymentRecord[]>(`${this.baseUrl}/admin/payments`, { params });
  }

  getAllReservations() {
    return this.http.get<ReservationResponse[]>(`${this.baseUrl}/admin/reservations`);
  }
}

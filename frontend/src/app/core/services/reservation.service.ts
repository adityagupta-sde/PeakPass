import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpHeaders, HttpParams } from '@angular/common/http';
import { environment } from '../../../environments/environment';
import { RedisAvailability, ReservationResponse } from '../models/peakpass.models';

@Injectable({ providedIn: 'root' })
export class ReservationService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${environment.apiBaseUrl}/bookings/v3`;

  reserve(
    payload: { userId: number; eventId: number; ticketTypeId: number; quantity: number },
    idempotencyKey?: string
  ) {
    let headers = new HttpHeaders();
    if (idempotencyKey) {
      headers = headers.set('Idempotency-Key', idempotencyKey);
    }
    return this.http.post<ReservationResponse>(`${this.baseUrl}/reserve`, payload, { headers });
  }

  getReservation(reservationId: string, userId?: number) {
    let params = new HttpParams();
    if (userId != null) params = params.set('userId', userId);
    return this.http.get<ReservationResponse>(`${this.baseUrl}/reservations/${reservationId}`, { params });
  }

  cancelReservation(reservationId: string, userId: number) {
    return this.http.post<ReservationResponse>(`${this.baseUrl}/cancel/${reservationId}`, { userId });
  }

  getRedisAvailability(eventId: number, ticketTypeId: number) {
    const params = new HttpParams().set('eventId', eventId).set('ticketTypeId', ticketTypeId);
    return this.http.get<RedisAvailability>(`${this.baseUrl}/availability`, { params });
  }
}

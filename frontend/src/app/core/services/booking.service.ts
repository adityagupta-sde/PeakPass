import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { environment } from '../../../environments/environment';
import { BookingResponse, TicketVerificationResponse } from '../models/peakpass.models';

@Injectable({ providedIn: 'root' })
export class BookingService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${environment.apiBaseUrl}/bookings`;

  getMyBookings() {
    return this.http.get<BookingResponse[]>(`${this.baseUrl}/my`);
  }

  getBookingById(bookingId: number) {
    return this.http.get<BookingResponse>(`${this.baseUrl}/${bookingId}`);
  }

  cancelBooking(bookingId: number) {
    return this.http.post<BookingResponse>(`${this.baseUrl}/${bookingId}/cancel`, {});
  }

  verifyTicketEntry(token: string) {
    return this.http.post<TicketVerificationResponse>(`${this.baseUrl}/verify-entry`, { token });
  }
}

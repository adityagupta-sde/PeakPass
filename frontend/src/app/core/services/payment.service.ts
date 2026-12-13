import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpHeaders, HttpParams } from '@angular/common/http';
import { environment } from '../../../environments/environment';
import {
  PaymentOrderResponse,
  PaymentStatusResponse,
  PaymentVerificationResponse
} from '../models/peakpass.models';

export interface RazorpaySuccessPayload {
  razorpay_order_id: string;
  razorpay_payment_id: string;
  razorpay_signature: string;
}

declare global {
  interface Window {
    Razorpay?: new (options: Record<string, unknown>) => {
      open: () => void;
      on: (event: string, handler: (response: unknown) => void) => void;
    };
  }
}

@Injectable({ providedIn: 'root' })
export class PaymentService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${environment.apiBaseUrl}/payments`;

  createOrder(reservationId: string, userId: number, idempotencyKey?: string) {
    let headers = new HttpHeaders();
    if (idempotencyKey) {
      headers = headers.set('Idempotency-Key', idempotencyKey);
    }
    return this.http.post<PaymentOrderResponse>(
      `${this.baseUrl}/orders`,
      { reservationId, userId },
      { headers }
    );
  }

  verifyPayment(payload: {
    userId: number;
    razorpayOrderId: string;
    razorpayPaymentId: string;
    razorpaySignature: string;
  }) {
    return this.http.post<PaymentVerificationResponse>(`${this.baseUrl}/verify`, payload);
  }

  getPaymentsByReservation(reservationId: string, userId?: number) {
    let params = new HttpParams();
    if (userId != null) params = params.set('userId', userId);
    return this.http.get<PaymentStatusResponse[]>(`${this.baseUrl}/reservation/${reservationId}`, { params });
  }

  isCheckoutScriptAvailable(): boolean {
    return typeof window !== 'undefined' && typeof window.Razorpay === 'function';
  }
}

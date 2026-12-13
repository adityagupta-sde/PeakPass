import http from 'k6/http';
import { check } from 'k6';

// Run PeakPass with SPRING_PROFILES_ACTIVE=benchmark when executing this script
// so SimulatedBenchmarkRazorpayGateway avoids hitting external Razorpay Test Mode rate limits.
export const options = {
  vus: Number(__ENV.VUS || 15),
  iterations: Number(__ENV.ITERATIONS || 45),
};

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const EVENT_ID = Number(__ENV.EVENT_ID || 1);
const TICKET_TYPE_ID = Number(__ENV.TICKET_TYPE_ID || 1);
const USER_ID = Number(__ENV.USER_ID || 1);
const JWT_TOKEN = __ENV.JWT_TOKEN || '';

export default function () {
  const headers = { 'Content-Type': 'application/json' };
  if (JWT_TOKEN) {
    headers['Authorization'] = `Bearer ${JWT_TOKEN}`;
  }

  const reserveRes = http.post(
    `${BASE_URL}/api/bookings/v3/reserve`,
    JSON.stringify({ userId: USER_ID, eventId: EVENT_ID, ticketTypeId: TICKET_TYPE_ID, quantity: 1 }),
    { headers }
  );

  check(reserveRes, { 'reserve 201 or 409': (r) => r.status === 201 || r.status === 409 });
  if (reserveRes.status !== 201) {
    return;
  }

  const reservationId = reserveRes.json('reservationId');
  const orderRes = http.post(
    `${BASE_URL}/api/payments/orders`,
    JSON.stringify({ reservationId, userId: USER_ID }),
    { headers }
  );

  check(orderRes, { 'order created (201)': (r) => r.status === 201 });
}

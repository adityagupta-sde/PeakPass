import http from 'k6/http';
import { check } from 'k6';

export const options = {
  scenarios: {
    redis_flash_sale: {
      executor: 'constant-arrival-rate',
      rate: Number(__ENV.RATE || 50),
      timeUnit: '1s',
      duration: __ENV.DURATION || '20s',
      preAllocatedVUs: 40,
      maxVUs: 100,
    },
  },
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

  const res = http.post(
    `${BASE_URL}/api/bookings/v3/reserve`,
    JSON.stringify({ userId: USER_ID, eventId: EVENT_ID, ticketTypeId: TICKET_TYPE_ID, quantity: 1 }),
    { headers }
  );

  check(res, {
    'reserved (201) or sold out (409)': (r) => r.status === 201 || r.status === 409,
  });
}

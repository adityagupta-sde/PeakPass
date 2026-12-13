import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
  stages: [
    { duration: '10s', target: 20 },
    { duration: '20s', target: 50 },
    { duration: '10s', target: 0 },
  ],
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<250'],
  },
};

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const EVENT_ID = __ENV.EVENT_ID || '1';
const TICKET_TYPE_ID = __ENV.TICKET_TYPE_ID || '1';

export default function () {
  const eventsRes = http.get(`${BASE_URL}/api/events`);
  check(eventsRes, { 'events status 200': (r) => r.status === 200 });

  const availRes = http.get(`${BASE_URL}/api/events/${EVENT_ID}/availability`);
  check(availRes, { 'availability status 200': (r) => r.status === 200 });

  const redisAvailRes = http.get(
    `${BASE_URL}/api/bookings/v3/availability?eventId=${EVENT_ID}&ticketTypeId=${TICKET_TYPE_ID}`
  );
  check(redisAvailRes, { 'redis availability status 200': (r) => r.status === 200 });

  sleep(0.2);
}

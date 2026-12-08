import http from 'k6/http'; // Fixed lower-case 'import' syntax
import { check } from 'k6';

export const options = {
  stages: [
    { duration: '30s', target: 50 },
    { duration: '1m',  target: 50 },

    { duration: '30s', target: 100 },
    { duration: '1m',  target: 100 },

    { duration: '30s', target: 500 },
    { duration: '1m',  target: 500 },

    { duration: '30s', target: 0 },
  ],

  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<100'],
  },
};

export default function () {
  const url = 'http://localhost:8080/api/v1/hotels/search';

  const payload = JSON.stringify({
    city: "Mumbai",
    startDate: "2026-09-01",
    endDate: "2026-09-05",
    roomsCount: 1,
    page: 0,
    size: 10
  });

  const params = {
    headers: {
      'Content-Type': 'application/json',
    },
  };

  const response = http.post(url, payload, params);

  check(response, {
    'status is 200': (r) => r.status === 200,
  });
}
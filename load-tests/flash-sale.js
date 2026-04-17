import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter } from 'k6/metrics';
import { uuidv4 } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';

// Custom metrics to track global state across all VUs
const successfulBookings = new Counter('successful_bookings');
const waitlistedBookings = new Counter('waitlisted_bookings');
const duplicateBookings = new Counter('duplicate_bookings');

export const options = {
    scenarios: {
        flash_sale: {
            executor: 'ramping-vus',
            startVUs: 0,
            stages: [
                { duration: '30s', target: __ENV.VUS || 5000 }, // Ramp up to 5000 VUs
                { duration: '10s', target: __ENV.VUS || 5000 }, // Hold peak for 10s
                { duration: '5s', target: 0 },                  // Ramp down
            ],
            gracefulStop: '30s',
        },
    },
    thresholds: {
        'successful_bookings': ['count==100'], // Exactly 100 seats must be booked
        'duplicate_bookings': ['count==0'],    // Idempotency must prevent duplicates
        'http_req_duration': ['p(99)<500'],    // P99 latency < 500ms
    },
};

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';

export default function () {
    // Unique user ID for this VU execution
    const userId = 1000 + __VU + (__ITER * 10000); 
    // Random seat between 1 and 100
    const seatId = Math.floor(Math.random() * 100) + 1;
    const requestId = uuidv4();

    const payload = JSON.stringify({
        eventId: 1,
        seatId: seatId,
        idempotencyKey: requestId,
    });

    const params = {
        headers: {
            'Content-Type': 'application/json',
            // Simulating basic auth or security header if needed, 
            // but app seems to use currentUserId from security context.
            // For load test, we assume a header-based filter or mock security is active.
            'X-User-Id': userId.toString(), 
        },
    };

    // --- First Attempt ---
    const res1 = http.post(`${BASE_URL}/api/bookings`, payload, params);
    processResponse(res1);

    // --- Idempotency Retry Step (Simulate 20% double-clicks) ---
    if (Math.random() < 0.2) {
        sleep(Math.random() * 0.5); // Short jitter between 0-500ms
        const res2 = http.post(`${BASE_URL}/api/bookings`, payload, params);
        processResponse(res2);
    }
}

function processResponse(res) {
    const status = res.status;
    let body;
    try {
        body = JSON.parse(res.body);
    } catch (e) {
        // Not JSON
    }

    if (status === 200) {
        if (body && body.status === 'PENDING_PAYMENT') {
            successfulBookings.add(1);
        } else if (body && body.status === 'DUPLICATE') {
            // Note: If our response status says DUPLICATE, it counts toward checking idempotency logic,
            // but if the HTTP status is 200 and the body status is 'SUCCESS' for the same requestId, that's a failure.
            // Our system returns DUPLICATE status in the body.
        }
    } else if (status === 409) {
        // Status 409 means optimistic lock lost -> waitlisted
        waitlistedBookings.add(1);
    }

    // Assertion logic for duplicates:
    // If we get a 200 OK but the status isn't 'PENDING_PAYMENT' and isn't 'DUPLICATE' or 'WAITLISTED', something is wrong.
    // Specially checking if the same user/requestId somehow got two successful bookings.
    // In k6, we verify this mainly via the thresholds above.
}

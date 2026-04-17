-- Prepare Event 1 with exactly 100 available seats for the load test
DELETE FROM seats WHERE event_id = 1;

INSERT INTO seats (event_id, seat_number, status, price_paise, version)
SELECT 1, s.num::text, 'AVAILABLE', 5000, 0
FROM generate_series(1, 100) AS s(num);

-- Ensure event 1 exists and has correct total_seats count (though logic doesn't strictly rely on this column)
UPDATE events SET total_seats = 100 WHERE id = 1;

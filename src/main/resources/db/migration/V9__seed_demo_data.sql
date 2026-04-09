-- ==========================================
-- Seed data for frontend demo (6 events, 20 seats each)
-- Event IDs match the hardcoded frontend cards
-- ==========================================

INSERT INTO events (id, name, venue, event_time, total_seats) VALUES
  (1, 'Arijit Singh Live',   'Jio World Garden, Mumbai',       '2025-10-25 19:00:00', 20),
  (2, 'IPL: MI vs RCB',      'MCA Stadium, Pune',              '2025-10-28 16:00:00', 20),
  (3, 'Zakir Khan Comedy',   'Talkatora Stadium, Delhi',       '2025-11-02 20:00:00', 20),
  (4, 'Coldplay India Tour', 'DY Patil Stadium, Bangalore',    '2025-01-18 18:00:00', 20),
  (5, 'WWE Live',            'Nehru Stadium, Chennai',         '2025-11-15 17:00:00', 20),
  (6, 'EDM Night',           'Hitex Ground, Hyderabad',        '2025-12-05 21:00:00', 20);

-- Reset the sequence so future inserts don't conflict
SELECT setval('events_id_seq', 6);

-- Generate 20 seats per event (seat numbers 1–20)
INSERT INTO seats (event_id, seat_number, status, version)
SELECT e.id, s.num::text, 'AVAILABLE', 0
FROM events e
CROSS JOIN generate_series(1, 20) AS s(num)
WHERE e.id BETWEEN 1 AND 6;

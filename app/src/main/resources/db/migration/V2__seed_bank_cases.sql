-- Starting cases so the page is not empty: three already resolved, four just came in.
INSERT INTO bank_case (id, business_key, status, title, created_at) VALUES
    ('7a1c0001-5b2e-4c3a-9d10-000000000001', 'BC-1001', 'Resolved', 'Card blocked after three wrong PIN attempts', '2026-12-01 09:15:00+05'),
    ('7a1c0001-5b2e-4c3a-9d10-000000000002', 'BC-1002', 'Resolved', 'Double charge for one payment in a grocery store', '2026-12-02 11:40:00+05'),
    ('7a1c0001-5b2e-4c3a-9d10-000000000003', 'BC-1003', 'Resolved', 'Transfer to another bank stuck for two days', '2026-12-03 15:05:00+05'),
    ('7a1c0001-5b2e-4c3a-9d10-000000000004', 'BC-1004', 'New', 'Unknown card payment abroad, client did not travel', '2026-12-10 08:30:00+05'),
    ('7a1c0001-5b2e-4c3a-9d10-000000000005', 'BC-1005', 'New', 'Cannot log in to mobile banking after phone change', '2026-12-10 10:20:00+05'),
    ('7a1c0001-5b2e-4c3a-9d10-000000000006', 'BC-1006', 'New', 'ATM took the card amount but gave out no cash', '2026-12-11 13:45:00+05'),
    ('7a1c0001-5b2e-4c3a-9d10-000000000007', 'BC-1007', 'New', 'Client asks to raise the daily transfer limit', '2026-12-11 17:10:00+05');

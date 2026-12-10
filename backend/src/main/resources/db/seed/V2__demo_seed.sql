-- Demo data: two agencies, their units and users (password "demo123"), and ~30 incidents each.
-- Lives in db/seed so a real deployment can leave it out (see README, "Demo data").

INSERT INTO agencies (id, name) VALUES
    (1, 'North County PD'),
    (2, 'South Valley PD');
SELECT setval('agencies_id_seq', 2);

INSERT INTO units (agency_id, call_sign, status)
SELECT 1, 'N-' || n, 'AVAILABLE' FROM generate_series(11, 18) AS n;
INSERT INTO units (agency_id, call_sign, status)
SELECT 2, 'S-' || n, 'AVAILABLE' FROM generate_series(21, 28) AS n;

-- bcrypt(10) of "demo123"
INSERT INTO users (agency_id, username, display_name, password_hash, role, unit_id) VALUES
    (1, 'dispatcher.north', 'Anna Kowalska', '$2a$10$5UE2sIfBDoDpXT0WnznQqeZ4zlWtSyDwcTHA8eCj3SHfR0Peva0v.', 'DISPATCHER', NULL),
    (1, 'officer.north',    'Tom Brennan',   '$2a$10$5UE2sIfBDoDpXT0WnznQqeZ4zlWtSyDwcTHA8eCj3SHfR0Peva0v.', 'OFFICER',
        (SELECT id FROM units WHERE agency_id = 1 AND call_sign = 'N-12')),
    (1, 'admin.north',      'Maria Lopez',   '$2a$10$5UE2sIfBDoDpXT0WnznQqeZ4zlWtSyDwcTHA8eCj3SHfR0Peva0v.', 'ADMIN',      NULL),
    (2, 'dispatcher.south', 'James Carter',  '$2a$10$5UE2sIfBDoDpXT0WnznQqeZ4zlWtSyDwcTHA8eCj3SHfR0Peva0v.', 'DISPATCHER', NULL),
    (2, 'officer.south',    'Priya Shah',    '$2a$10$5UE2sIfBDoDpXT0WnznQqeZ4zlWtSyDwcTHA8eCj3SHfR0Peva0v.', 'OFFICER',
        (SELECT id FROM units WHERE agency_id = 2 AND call_sign = 'S-22'));

DO $$
DECLARE
    streets   TEXT[] := ARRAY['Oak Street', 'Mill Road', 'Harbor Avenue', 'Pine Lane', 'Station Road',
                              'Maple Drive', 'Church Street', 'River Walk', 'Elm Court', 'Market Square'];
    kinds     TEXT[] := ARRAY['MEDICAL', 'FIRE', 'TRAFFIC', 'THEFT', 'ASSAULT', 'BURGLARY', 'DISTURBANCE', 'OTHER'];
    texts     TEXT[] := ARRAY['Elderly man collapsed, breathing',
                              'Smoke seen coming from the roof',
                              'Two-car collision, no injuries reported',
                              'Bicycle stolen from rack outside shop',
                              'Fight reported outside bar, two people involved',
                              'Rear window smashed, house unoccupied',
                              'Loud music and shouting, neighbours complaining',
                              'Suspicious parked vehicle, engine running'];
    -- Units busy with the active seed incidents, by incident position (4..8 = newest active ones).
    busy      TEXT[];
    ag        RECORD;
    i         INT;
    created   TIMESTAMPTZ;
    st        TEXT;
    inc_id    BIGINT;
    creator   BIGINT;
    unit_ref  BIGINT;
    seq       INT;
BEGIN
    FOR ag IN SELECT id, CASE id WHEN 1 THEN 'N' ELSE 'S' END AS prefix,
                     CASE id WHEN 1 THEN 10 ELSE 20 END AS base
              FROM agencies ORDER BY id LOOP
        SELECT id INTO creator FROM users
         WHERE agency_id = ag.id AND role = 'DISPATCHER' ORDER BY id LIMIT 1;

        FOR i IN 1..30 LOOP
            -- i = 1 is the newest incident; numbers increase with creation time.
            created := date_trunc('milliseconds', now() - (i * INTERVAL '47 minutes'));
            seq := 31 - i;
            st := CASE
                      WHEN i <= 3 THEN 'NEW'
                      WHEN i <= 6 THEN 'DISPATCHED'
                      WHEN i <= 8 THEN 'ON_SCENE'
                      ELSE 'CLOSED'
                  END;

            INSERT INTO incidents (agency_id, number, type, priority, status, address, description,
                                   created_at, updated_at, created_by, version)
            VALUES (ag.id,
                    'INC-' || to_char(created AT TIME ZONE 'UTC', 'YYYY') || '-' || lpad(seq::TEXT, 6, '0'),
                    kinds[1 + (i % 8)],
                    'P' || (1 + (i % 4)),
                    st,
                    (i * 7 % 90 + 1) || ' ' || streets[1 + (i % 10)],
                    texts[1 + (i % 8)],
                    created,
                    created + INTERVAL '5 minutes',
                    creator,
                    CASE st WHEN 'NEW' THEN 0 ELSE 2 END)
            RETURNING id INTO inc_id;

            -- Active incidents 4..8 each have one unit: x1, x3, x4, x5, x6 (x2 stays free for the officer demo).
            IF i BETWEEN 4 AND 8 THEN
                SELECT id INTO unit_ref FROM units
                 WHERE agency_id = ag.id
                   AND call_sign = ag.prefix || '-' || (ag.base + (ARRAY[1, 3, 4, 5, 6])[i - 3]);
                INSERT INTO incident_assignments (agency_id, incident_id, unit_id, assigned_at, assigned_by)
                VALUES (ag.id, inc_id, unit_ref, created + INTERVAL '2 minutes', creator);
                UPDATE units
                   SET status = CASE st WHEN 'ON_SCENE' THEN 'ON_SCENE' ELSE 'EN_ROUTE' END,
                       updated_at = created + INTERVAL '2 minutes'
                 WHERE id = unit_ref;
            -- Closed incidents keep a released assignment as history.
            ELSIF st = 'CLOSED' THEN
                SELECT id INTO unit_ref FROM units
                 WHERE agency_id = ag.id AND call_sign = ag.prefix || '-' || (ag.base + 1 + (i % 8));
                INSERT INTO incident_assignments (agency_id, incident_id, unit_id, assigned_at, assigned_by, released_at)
                VALUES (ag.id, inc_id, unit_ref, created + INTERVAL '2 minutes', creator, created + INTERVAL '40 minutes');
            END IF;

            INSERT INTO audit_entries (agency_id, at, actor, action, entity_type, entity_id, details)
            SELECT ag.id, created, u.username, 'INCIDENT_CREATED', 'INCIDENT', inc_id,
                   'priority=P' || (1 + (i % 4)) || ' type=' || kinds[1 + (i % 8)]
              FROM users u WHERE u.id = creator;
        END LOOP;

        UPDATE agencies SET incident_seq = 30 WHERE id = ag.id;

        -- One unit per agency is out of service.
        UPDATE units SET status = 'OUT_OF_SERVICE'
         WHERE agency_id = ag.id AND call_sign = ag.prefix || '-' || (ag.base + 8);
    END LOOP;
END $$;

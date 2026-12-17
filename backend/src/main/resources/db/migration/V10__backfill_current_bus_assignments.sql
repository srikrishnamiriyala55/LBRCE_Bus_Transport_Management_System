-- Repair the current year if it was created before rollover copied assignments.
INSERT INTO bus_incharge_assignment
    (bus_id, incharge_id, academic_year_id, assigned_at, status, assigned_by)
SELECT b.id, i.id, y.id, NOW(6), 'ACTIVE', 'ROLLOVER_BACKFILL'
FROM bus b
JOIN incharge i ON i.id = b.incharge_id
JOIN academic_year y ON y.active = TRUE
WHERE b.status = 'ACTIVE' AND i.status = 'ACTIVE'
  AND NOT EXISTS (
      SELECT 1 FROM bus_incharge_assignment a
      WHERE a.bus_id = b.id AND a.incharge_id = i.id AND a.academic_year_id = y.id
  );

SELECT COALESCE(json_agg(row_to_json(q)),'[]'::json) FROM (-- Ordered/self pair baseline: repeated base support does not erase a derivation.
SELECT l.city AS group_value, l.id AS p1_rid, r.id AS p2_rid
FROM personnel AS l, personnel AS r
WHERE l.city = r.city AND l.city = 'Paris'
ORDER BY l.id,r.id) q;

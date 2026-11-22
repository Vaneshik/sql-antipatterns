WITH g AS (SELECT p1.city AS group_value, p1.id AS p1_rid, p2.id AS p2_rid FROM personnel AS p1 JOIN personnel AS p2 ON p1.city = p2.city AND p1.id < p2.id WHERE p1.city IS NOT DISTINCT FROM 'Paris' ORDER BY p1_rid, p2_rid), m AS (SELECT l.city AS group_value, l.id AS p1_rid, r.id AS p2_rid
FROM personnel AS l, personnel AS r
WHERE l.city = r.city AND l.id < r.id AND l.city = 'Paris'
ORDER BY l.id,r.id) SELECT json_build_object('generated_minus_manual',(SELECT count(*) FROM (SELECT * FROM g EXCEPT ALL SELECT * FROM m)d),'manual_minus_generated',(SELECT count(*) FROM (SELECT * FROM m EXCEPT ALL SELECT * FROM g)d));

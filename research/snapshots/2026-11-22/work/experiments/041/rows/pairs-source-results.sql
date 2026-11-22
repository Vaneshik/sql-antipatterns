SELECT COALESCE(json_agg(row_to_json(q)),'[]'::json) FROM (SELECT p1.city, COUNT(*) AS pair_count FROM personnel AS p1 JOIN personnel AS p2 ON p1.city = p2.city AND p1.id < p2.id GROUP BY p1.city) q;

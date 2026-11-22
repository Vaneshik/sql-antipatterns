SELECT p1.city AS group_value, p1.id AS p1_rid, p2.id AS p2_rid FROM personnel AS p1 JOIN personnel AS p2 ON p1.city = p2.city WHERE p1.city IS NOT DISTINCT FROM 'Paris' ORDER BY p1_rid, p2_rid;

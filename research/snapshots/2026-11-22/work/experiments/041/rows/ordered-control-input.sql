SELECT p1.city, COUNT(*) AS pair_count FROM personnel AS p1 JOIN personnel AS p2 ON p1.city = p2.city GROUP BY p1.city;

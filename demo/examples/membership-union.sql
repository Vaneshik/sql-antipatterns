SELECT c.id, c.name
FROM customer c
WHERE c.id IN (
  SELECT DISTINCT customer_id FROM orders WHERE id > 0
  UNION
  SELECT DISTINCT customer_id FROM orders WHERE status IS NULL
);

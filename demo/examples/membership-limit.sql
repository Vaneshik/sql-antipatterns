SELECT c.id, c.name
FROM customer c
WHERE c.id IN (
  SELECT DISTINCT customer_id FROM orders
  ORDER BY customer_id
  LIMIT 2
);

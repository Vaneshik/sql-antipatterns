SELECT c.id, COUNT(o.id) AS orders_count, COUNT(p.id) AS payment_count
FROM customer c
LEFT JOIN orders o ON o.customer_id = c.id
LEFT JOIN payment p ON p.customer_id = c.id
GROUP BY c.id;

SELECT p.id, m.customer_id
FROM payment p
JOIN (
    SELECT customer_id, MAX(paid_at) AS latest
    FROM payment
    GROUP BY customer_id
) m ON p.paid_at = m.latest;

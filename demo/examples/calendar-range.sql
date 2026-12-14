SELECT id, customer_id FROM payment
WHERE date_trunc('day', paid_at) = '2024-02-29';

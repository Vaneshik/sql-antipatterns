SELECT o.id,
       (SELECT c.name FROM customer c WHERE c.id = o.customer_id) AS buyer,
       (SELECT c.id FROM customer c WHERE c.id = o.customer_id) AS buyer_id
FROM orders o;

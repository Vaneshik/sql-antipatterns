SELECT (SELECT COUNT(*) FROM orders),
 (SELECT COUNT(DISTINCT customer_id) FROM orders),
 (SELECT SUM(total_cents) FROM orders),
 (SELECT COUNT(*) FROM items),
 (SELECT SUM(quantity) FROM items);

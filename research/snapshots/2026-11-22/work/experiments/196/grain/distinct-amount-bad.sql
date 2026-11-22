SELECT SUM(DISTINCT o.total_cents) FROM orders AS o JOIN items AS i ON o.order_id=i.order_id;

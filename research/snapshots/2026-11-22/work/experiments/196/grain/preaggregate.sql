WITH per_order_items AS (
  SELECT order_id, COUNT(*) AS line_item_count, SUM(quantity) AS item_quantity
  FROM items GROUP BY order_id
)
SELECT COUNT(*), COUNT(DISTINCT o.customer_id), SUM(o.total_cents),
       SUM(COALESCE(i.line_item_count,0)), SUM(COALESCE(i.item_quantity,0))
FROM orders AS o LEFT JOIN per_order_items AS i ON o.order_id=i.order_id;

WITH filtered_orders_cte AS (
  SELECT
    id,
    item_id
  FROM
    sqlmesh_example.incremental_model
  WHERE
    item_id IN (1, 2)
)
SELECT
  item_id,
  COUNT(DISTINCT id) AS num_orders
FROM
  filtered_orders_cte
GROUP BY item_id
\gdesc

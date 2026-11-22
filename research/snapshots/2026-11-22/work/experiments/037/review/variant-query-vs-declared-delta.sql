WITH actual AS (WITH filtered_orders_cte AS (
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
), expected(item_id,num_orders) AS (VALUES (1,2), (2,1)) SELECT (SELECT count(*) FROM (SELECT * FROM actual EXCEPT ALL SELECT * FROM expected) d) AS actual_minus_expected, (SELECT count(*) FROM (SELECT * FROM expected EXCEPT ALL SELECT * FROM actual) d) AS expected_minus_actual;

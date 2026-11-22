WITH actual AS (WITH filtered_orders_cte AS (
  SELECT
    id,
    item_id
  FROM
    sqlmesh_example.incremental_model
  WHERE
    item_id IN (1, 2)
)
SELECT * FROM filtered_orders_cte), expected(id,item_id) AS (VALUES (1,1), (2,1), (3,2)) SELECT (SELECT count(*) FROM (SELECT * FROM actual EXCEPT ALL SELECT * FROM expected) d) AS actual_minus_expected, (SELECT count(*) FROM (SELECT * FROM expected EXCEPT ALL SELECT * FROM actual) d) AS expected_minus_actual;

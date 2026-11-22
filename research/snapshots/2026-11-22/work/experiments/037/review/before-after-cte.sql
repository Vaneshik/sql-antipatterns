WITH old AS (WITH filtered_orders_cte AS (
  SELECT
    id,
    item_id
  FROM
    sqlmesh_example.incremental_model
  WHERE
    item_id = 1
)
SELECT * FROM filtered_orders_cte), new AS (WITH filtered_orders_cte AS (
  SELECT
    id,
    item_id
  FROM
    sqlmesh_example.incremental_model
  WHERE
    item_id IN (1, 2)
)
SELECT * FROM filtered_orders_cte) SELECT (SELECT count(*) FROM (SELECT * FROM old EXCEPT ALL SELECT * FROM new)d) AS old_minus_new, (SELECT count(*) FROM (SELECT * FROM new EXCEPT ALL SELECT * FROM old)d) AS new_minus_old;

SELECT category,COUNT(*) AS votes,COUNT(DISTINCT item_id) AS items FROM annotations GROUP BY category ORDER BY category;
SELECT rater_id AS rater,category,COUNT(*) AS votes FROM annotations GROUP BY rater_id,category ORDER BY rater_id,category;
SELECT item_id FROM annotations GROUP BY item_id HAVING COUNT(DISTINCT category)>1 ORDER BY item_id;
SELECT DISTINCT item_id FROM annotations WHERE category IN ('network','disk') ORDER BY item_id;

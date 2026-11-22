BEGIN;
SET LOCAL statement_timeout = '15s';
CREATE SCHEMA vkr007_03;
CREATE TABLE vkr007_03.numbers (k integer PRIMARY KEY CHECK (k BETWEEN -100 AND 100));
INSERT INTO vkr007_03.numbers (k) VALUES (-2),(0),(2),(3);
CREATE TEMP VIEW original_capture AS SELECT ABS(k) AS magnitude FROM vkr007_03.numbers WHERE k >= 0 GROUP BY ABS(k);
CREATE TEMP VIEW candidate_capture_0 AS SELECT ABS(k) AS magnitude FROM vkr007_03.numbers WHERE k >= 0;
SELECT jsonb_build_object('case','O03','original',COALESCE((SELECT jsonb_agg(to_jsonb(z)) FROM (SELECT ABS(k) AS magnitude FROM vkr007_03.numbers WHERE k >= 0 GROUP BY ABS(k)) z), '[]'::jsonb),'originalMetadata',(SELECT jsonb_agg(jsonb_build_object('name',attname,'type',pg_catalog.format_type(atttypid,atttypmod),'notNull',attnotnull) ORDER BY attnum) FROM pg_catalog.pg_attribute WHERE attrelid='pg_temp.original_capture'::regclass AND attnum>0 AND NOT attisdropped),'candidate_0',jsonb_build_object('id','remove_group','rows',COALESCE((SELECT jsonb_agg(to_jsonb(z)) FROM (SELECT ABS(k) AS magnitude FROM vkr007_03.numbers WHERE k >= 0) z), '[]'::jsonb),'metadata',(SELECT jsonb_agg(jsonb_build_object('name',attname,'type',pg_catalog.format_type(atttypid,atttypmod),'notNull',attnotnull) ORDER BY attnum) FROM pg_catalog.pg_attribute WHERE attrelid='pg_temp.candidate_capture_0'::regclass AND attnum>0 AND NOT attisdropped),'bagDifference',(SELECT count(*) FROM (((SELECT ABS(k) AS magnitude FROM vkr007_03.numbers WHERE k >= 0 GROUP BY ABS(k)) EXCEPT ALL (SELECT ABS(k) AS magnitude FROM vkr007_03.numbers WHERE k >= 0)) UNION ALL ((SELECT ABS(k) AS magnitude FROM vkr007_03.numbers WHERE k >= 0) EXCEPT ALL (SELECT ABS(k) AS magnitude FROM vkr007_03.numbers WHERE k >= 0 GROUP BY ABS(k)))) diff)));
ROLLBACK;

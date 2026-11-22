BEGIN;
SET LOCAL statement_timeout = '15s';
CREATE SCHEMA vkr007_01;
CREATE TABLE vkr007_01.items (id integer PRIMARY KEY, amount integer);
INSERT INTO vkr007_01.items (id,amount) VALUES (11,5),(12,NULL);
CREATE TEMP VIEW original_capture AS SELECT DISTINCT id AS "item id", amount AS amount FROM vkr007_01.items;
CREATE TEMP VIEW candidate_capture_0 AS SELECT id AS "item id", amount AS amount FROM vkr007_01.items;
SELECT jsonb_build_object('case','O01','original',COALESCE((SELECT jsonb_agg(to_jsonb(z)) FROM (SELECT DISTINCT id AS "item id", amount AS amount FROM vkr007_01.items) z), '[]'::jsonb),'originalMetadata',(SELECT jsonb_agg(jsonb_build_object('name',attname,'type',pg_catalog.format_type(atttypid,atttypmod),'notNull',attnotnull) ORDER BY attnum) FROM pg_catalog.pg_attribute WHERE attrelid='pg_temp.original_capture'::regclass AND attnum>0 AND NOT attisdropped),'candidate_0',jsonb_build_object('id','remove_dedup','rows',COALESCE((SELECT jsonb_agg(to_jsonb(z)) FROM (SELECT id AS "item id", amount AS amount FROM vkr007_01.items) z), '[]'::jsonb),'metadata',(SELECT jsonb_agg(jsonb_build_object('name',attname,'type',pg_catalog.format_type(atttypid,atttypmod),'notNull',attnotnull) ORDER BY attnum) FROM pg_catalog.pg_attribute WHERE attrelid='pg_temp.candidate_capture_0'::regclass AND attnum>0 AND NOT attisdropped),'bagDifference',(SELECT count(*) FROM (((SELECT DISTINCT id AS "item id", amount AS amount FROM vkr007_01.items) EXCEPT ALL (SELECT id AS "item id", amount AS amount FROM vkr007_01.items)) UNION ALL ((SELECT id AS "item id", amount AS amount FROM vkr007_01.items) EXCEPT ALL (SELECT DISTINCT id AS "item id", amount AS amount FROM vkr007_01.items))) diff)));
ROLLBACK;

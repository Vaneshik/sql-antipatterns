BEGIN;
SET LOCAL statement_timeout = '15s';
CREATE SCHEMA vkr007_02;
CREATE TABLE vkr007_02.items (k integer UNIQUE, payload integer);
INSERT INTO vkr007_02.items (k,payload) VALUES (NULL,7),(NULL,7),(4,8);
CREATE TEMP VIEW original_capture AS SELECT DISTINCT k AS key_value, payload AS payload FROM vkr007_02.items;
CREATE TEMP VIEW candidate_capture_0 AS SELECT k AS key_value, payload AS payload FROM vkr007_02.items;
SELECT jsonb_build_object('case','O02','original',COALESCE((SELECT jsonb_agg(to_jsonb(z)) FROM (SELECT DISTINCT k AS key_value, payload AS payload FROM vkr007_02.items) z), '[]'::jsonb),'originalMetadata',(SELECT jsonb_agg(jsonb_build_object('name',attname,'type',pg_catalog.format_type(atttypid,atttypmod),'notNull',attnotnull) ORDER BY attnum) FROM pg_catalog.pg_attribute WHERE attrelid='pg_temp.original_capture'::regclass AND attnum>0 AND NOT attisdropped),'candidate_0',jsonb_build_object('id','remove_dedup','rows',COALESCE((SELECT jsonb_agg(to_jsonb(z)) FROM (SELECT k AS key_value, payload AS payload FROM vkr007_02.items) z), '[]'::jsonb),'metadata',(SELECT jsonb_agg(jsonb_build_object('name',attname,'type',pg_catalog.format_type(atttypid,atttypmod),'notNull',attnotnull) ORDER BY attnum) FROM pg_catalog.pg_attribute WHERE attrelid='pg_temp.candidate_capture_0'::regclass AND attnum>0 AND NOT attisdropped),'bagDifference',(SELECT count(*) FROM (((SELECT DISTINCT k AS key_value, payload AS payload FROM vkr007_02.items) EXCEPT ALL (SELECT k AS key_value, payload AS payload FROM vkr007_02.items)) UNION ALL ((SELECT k AS key_value, payload AS payload FROM vkr007_02.items) EXCEPT ALL (SELECT DISTINCT k AS key_value, payload AS payload FROM vkr007_02.items))) diff)));
ROLLBACK;

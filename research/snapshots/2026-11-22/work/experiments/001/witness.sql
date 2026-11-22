\set ON_ERROR_STOP on
BEGIN;
CREATE SCHEMA a;
CREATE SCHEMA b;
CREATE TABLE a.t (id integer NOT NULL);
CREATE TABLE b.t (id integer PRIMARY KEY);
CREATE TABLE b.u (id integer PRIMARY KEY);
INSERT INTO a.t VALUES (1), (1);
INSERT INTO b.t VALUES (1);
INSERT INTO b.u VALUES (1);
SELECT version();
SELECT 'original_same_basename' AS query, array_agg(id) AS bag FROM
 (SELECT DISTINCT l.id FROM a.t l LEFT JOIN b.t r ON l.id=r.id) q;
SELECT 'candidate_without_distinct' AS query, array_agg(id) AS bag FROM
 (SELECT l.id FROM a.t l) q;
SELECT 'different_basename_control' AS query, array_agg(id) AS bag FROM
 (SELECT DISTINCT l.id FROM a.t l LEFT JOIN b.u r ON l.id=r.id) q;
SELECT count(*) AS bidirectional_except_all_difference FROM (
  ((SELECT DISTINCT l.id FROM a.t l LEFT JOIN b.t r ON l.id=r.id)
   EXCEPT ALL (SELECT l.id FROM a.t l))
  UNION ALL
  ((SELECT l.id FROM a.t l)
   EXCEPT ALL (SELECT DISTINCT l.id FROM a.t l LEFT JOIN b.t r ON l.id=r.id))
) q;
ROLLBACK;

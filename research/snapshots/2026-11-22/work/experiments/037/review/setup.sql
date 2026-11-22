CREATE SCHEMA sqlmesh_example;
CREATE TABLE sqlmesh_example.incremental_model(id integer, item_id integer);
INSERT INTO sqlmesh_example.incremental_model VALUES(1,1),(2,1),(3,2);

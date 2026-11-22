BEGIN; CREATE TEMP TABLE students(id integer PRIMARY KEY); CREATE TEMP TABLE takes(student_id integer NOT NULL REFERENCES students(id),area text NOT NULL,grade text NOT NULL);
INSERT INTO students VALUES (1),(2);
INSERT INTO takes VALUES (1,'Systems','A'),(1,'Systems','B'),(2,'Systems','B'),(2,'Arts','A');
SELECT json_build_object('candidate','independent_exists','output',COALESCE((SELECT json_agg(id ORDER BY id) FROM (SELECT s.id FROM students s WHERE EXISTS(SELECT 1 FROM takes t WHERE t.student_id=s.id AND t.area='Systems') AND EXISTS(SELECT 1 FROM takes t WHERE t.student_id=s.id AND t.grade='A') ORDER BY s.id) q),'[]'::json));
SELECT json_build_object('candidate','some_systems_A','output',COALESCE((SELECT json_agg(id ORDER BY id) FROM (SELECT s.id FROM students s WHERE EXISTS(SELECT 1 FROM takes t WHERE t.student_id=s.id AND t.area='Systems' AND t.grade='A') ORDER BY s.id) q),'[]'::json));
SELECT json_build_object('candidate','all_systems_A','output',COALESCE((SELECT json_agg(id ORDER BY id) FROM (SELECT s.id FROM students s WHERE EXISTS(SELECT 1 FROM takes t WHERE t.student_id=s.id AND t.area='Systems') AND NOT EXISTS(SELECT 1 FROM takes t WHERE t.student_id=s.id AND t.area='Systems' AND t.grade<>'A') ORDER BY s.id) q),'[]'::json));
ROLLBACK;

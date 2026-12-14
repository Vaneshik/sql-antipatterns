CREATE TABLE customer (id integer PRIMARY KEY, name varchar(100));
CREATE TABLE orders (id integer PRIMARY KEY, customer_id integer, status varchar(20));
CREATE TABLE payment (id integer PRIMARY KEY, customer_id integer, paid_at timestamp NOT NULL);

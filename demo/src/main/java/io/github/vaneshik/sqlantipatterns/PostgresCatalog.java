package io.github.vaneshik.sqlantipatterns;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Read every referenced relation, attribute and usable key in one PostgreSQL statement snapshot. */
final class PostgresCatalog {
    private static final ObjectMapper JSON = new ObjectMapper();

    record Index(boolean primaryKey, boolean nullsEqual, List<Integer> attributes) {}

    record ForeignKey(long parent, List<String> fields, List<String> referenced) {}

    record Estimate(String field, double distinctValues, double nullFraction, double commonFraction, int commonValues,
                    boolean sampledZero) {
        boolean hasSparseTail(double rows) {
            double otherValues = distinctValues - commonValues;
            double otherRows = rows * (1 - nullFraction - commonFraction);
            return rows > 0 && commonFraction >= .60 && otherValues > 0
                    && otherRows > 0 && otherRows <= 1.5 * otherValues;
        }
    }

    record Relation(long id, String schema, String name, boolean unqualified, boolean stable,
                    boolean builtinCount, boolean hashPressure, Set<String> overloads, List<String> btreeHeads,
                    List<PostgresSchema.Column> columns, List<Index> indexes, List<ForeignKey> foreignKeys,
                    double estimatedRows, List<Estimate> estimates, List<String> numericChecks) {
        boolean builtinAggregates() {
            return Collections.disjoint(overloads, List.of("count", "min", "max", "sum", "avg", "=", ">", ">=", "<>"));
        }

        boolean builtinPredicates() {
            return Collections.disjoint(overloads, List.of("=", "<>", "<", ">", "<=", ">=", "bool_or", "bool_and"));
        }
    }

    // Test for a complete numeric zero element on the server. Never export
    // sampled values or histograms, or run an opaque type's output function.
    private static final String SAMPLED_ZERO = """
            CASE WHEN NOT c.relrowsecurity AND EXISTS (
                SELECT 1 FROM pg_catalog.pg_attribute a
                WHERE a.attrelid = c.oid AND a.attname = s.attname
                  AND a.atttypid IN ('pg_catalog.int2'::pg_catalog.regtype, 'pg_catalog.int4'::pg_catalog.regtype,
                                     'pg_catalog.int8'::pg_catalog.regtype, 'pg_catalog.numeric'::pg_catalog.regtype,
                                     'pg_catalog.float4'::pg_catalog.regtype, 'pg_catalog.float8'::pg_catalog.regtype)
            ) THEN COALESCE(s.most_common_vals::text, '') OPERATOR(pg_catalog.~) '[{,]-?0([.]0+)?[,}]'
                OR COALESCE(s.histogram_bounds::text, '') OPERATOR(pg_catalog.~) '[{,]-?0([.]0+)?[,}]'
            ELSE false END
            """;

    private static final String ESTIMATES = """
            (SELECT pg_catalog.json_agg(d) FROM (
                SELECT s.attname AS field,
                       CASE WHEN s.n_distinct < 0 THEN -s.n_distinct * c.reltuples
                            ELSE s.n_distinct END AS "distinctValues",
                       s.null_frac AS "nullFraction",
                       COALESCE(pg_catalog.cardinality(s.most_common_freqs), 0) AS "commonValues",
                       COALESCE((SELECT pg_catalog.sum(f::float8)
                                 FROM pg_catalog.unnest(s.most_common_freqs) AS f), 0) AS "commonFraction",
                       %s AS "sampledZero"
                FROM pg_catalog.pg_stats s
                WHERE s.schemaname = n.nspname AND s.tablename = c.relname AND NOT s.inherited
            ) d)
            """;

    private static final String NUMERIC_CHECKS = """
            ARRAY(SELECT pg_catalog.pg_get_expr(k.conbin, k.conrelid)
                  FROM pg_catalog.pg_constraint k
                  JOIN pg_catalog.pg_attribute a ON a.attrelid = k.conrelid AND a.attnum = k.conkey[1]
                  JOIN pg_catalog.pg_type t ON t.oid = a.atttypid
                  WHERE k.conrelid = c.oid AND k.contype = 'c' AND k.convalidated %s
                    AND pg_catalog.cardinality(k.conkey) = 1 AND t.typnamespace = 'pg_catalog'::pg_catalog.regnamespace
                    AND t.typname IN ('int2','int4','int8','numeric','float4','float8'))
            """;

    private static final String METADATA = """
            SELECT c.oid::bigint AS relation_id, n.nspname, c.relname, c.reltuples, %s AS estimates, %s AS numeric_checks,
                   c.relkind = 'r' AND NOT c.relrowsecurity AND NOT c.relhassubclass AS stable,
                   -- Cost hint only. Even the aligned tuple header is about 24 bytes on 64-bit PostgreSQL.
                   c.reltuples * 24 > pg_catalog.pg_size_bytes(pg_catalog.current_setting('work_mem'))
                       * COALESCE(pg_catalog.current_setting('hash_mem_multiplier', true)::float8, 1) AS hash_pressure,
                   pg_catalog.to_regprocedure('count()') = 'pg_catalog.count()'::pg_catalog.regprocedure
                   AND pg_catalog.to_regoperator('>=(bigint,integer)') =
                       'pg_catalog.>=(bigint,integer)'::pg_catalog.regoperator AS builtin_count,
                   ARRAY(
                       SELECT p.proname::text FROM pg_catalog.pg_proc p
                       WHERE p.proname IN ('count', 'min', 'max', 'sum', 'avg', 'upper', 'lower', 'abs',
                                           'bool_or', 'bool_and', 'length', 'date', 'date_trunc', 'age', 'substr', 'substring', 'concat',
                                           'round', 'trunc', 'sign', 'sqrt', 'ln', 'exp', 'floor', 'ceil', 'ceiling',
                                           'sin', 'cos', 'degrees', 'radians', 'ascii', 'initcap', 'format', 'concat_ws',
                                           'convert_to', 'convert_from', 'octet_length', 'char_length', 'character_length',
                                           'is_normalized', 'timezone', 'date_bin')
                         AND p.pronamespace <> 'pg_catalog'::pg_catalog.regnamespace
                         AND pg_catalog.pg_function_is_visible(p.oid)
                       UNION
                       SELECT op.oprname::text FROM pg_catalog.pg_operator op
                       JOIN pg_catalog.pg_type t ON t.oid = COALESCE(NULLIF(op.oprleft, 0), op.oprright)
                       WHERE op.oprname IN ('=', '<>', '>', '>=', '<', '<=', '+', '-', '*', '/', '%%',
                                            '~~', '!~~', '~~*', '!~~*', '||')
                         AND op.oprnamespace <> 'pg_catalog'::pg_catalog.regnamespace
                         AND t.typnamespace = 'pg_catalog'::pg_catalog.regnamespace
                         AND pg_catalog.pg_operator_is_visible(op.oid)
                   ) AS overloads,
                   ARRAY(SELECT pg_catalog.pg_get_indexdef(i.indexrelid, 1, false)
                         FROM pg_catalog.pg_index i
                         JOIN pg_catalog.pg_class ix ON ix.oid = i.indexrelid
                         JOIN pg_catalog.pg_am am ON am.oid = ix.relam
                         WHERE i.indrelid = c.oid AND am.amname = 'btree'
                           AND i.indisvalid AND i.indisready AND i.indpred IS NULL) AS btree_heads,
                   (SELECT pg_catalog.json_agg(f ORDER BY f.number) FROM (
                       SELECT a.attname AS name,
                              CASE WHEN t.typnamespace = 'pg_catalog'::pg_catalog.regnamespace THEN t.typname
                                   ELSE 'opaque' END AS "postgresType",
                              a.attnotnull AS "notNull", a.attnum AS number, a.atttypmod AS modifier,
                              elem.typname AS element, a.attcollation <> 0 AS collatable,
                              COALESCE(co.oid = 'pg_catalog."default"'::pg_catalog.regcollation
                                       AND co.collisdeterministic, false) AS "defaultCollation"
                       FROM pg_catalog.pg_attribute a
                       JOIN pg_catalog.pg_type t ON t.oid = a.atttypid
                       LEFT JOIN pg_catalog.pg_type elem ON elem.oid = t.typelem AND elem.typarray = t.oid
                            AND t.typnamespace = 'pg_catalog'::pg_catalog.regnamespace
                       LEFT JOIN pg_catalog.pg_collation co ON co.oid = a.attcollation
                       WHERE a.attrelid = c.oid AND a.attnum > 0 AND NOT a.attisdropped
                   ) f) AS columns,
                   (SELECT pg_catalog.json_agg(ix) FROM (
                       SELECT i.indisprimary AS "primaryKey", pg_catalog.bool_and(%s) AS "nullsEqual",
                              pg_catalog.array_agg(a.attnum::integer ORDER BY k.position) AS attributes
                       FROM pg_catalog.pg_index i
                       CROSS JOIN LATERAL pg_catalog.unnest(i.indkey) WITH ORDINALITY AS k(attnum, position)
                       JOIN pg_catalog.pg_attribute a ON a.attrelid = i.indrelid AND a.attnum = k.attnum
                       JOIN pg_catalog.pg_opclass op ON op.oid = i.indclass[(k.position - 1)::integer]
                       WHERE i.indrelid = c.oid AND i.indisunique AND i.indisvalid AND i.indisready
                         AND i.indimmediate AND i.indpred IS NULL AND i.indexprs IS NULL
                         AND k.position <= i.indnkeyatts
                         AND i.indcollation[(k.position - 1)::integer] = a.attcollation AND op.opcdefault
                         AND NOT EXISTS (SELECT 1 FROM pg_catalog.pg_inherits h WHERE h.inhparent = i.indrelid)
                       GROUP BY i.indexrelid, i.indisprimary, i.indnkeyatts
                       HAVING pg_catalog.count(*) = i.indnkeyatts
                       ORDER BY i.indexrelid
                   ) ix) AS indexes,
                   (SELECT pg_catalog.json_agg(fk) FROM (
                       SELECT f.confrelid::bigint AS parent,
                              pg_catalog.array_agg(a.attname ORDER BY k.pos) AS fields,
                              pg_catalog.array_agg(b.attname ORDER BY k.pos) AS referenced
                       FROM pg_catalog.pg_constraint f
                       CROSS JOIN LATERAL pg_catalog.generate_subscripts(f.conkey, 1) k(pos)
                       JOIN pg_catalog.pg_attribute a ON a.attrelid = f.conrelid AND a.attnum = f.conkey[k.pos]
                       JOIN pg_catalog.pg_attribute b ON b.attrelid = f.confrelid AND b.attnum = f.confkey[k.pos]
                       JOIN pg_catalog.pg_operator op ON op.oid = f.conpfeqop[k.pos]
                       WHERE f.conrelid = c.oid AND f.contype = 'f' AND f.convalidated AND NOT f.condeferrable
                         AND op.oprnamespace = 'pg_catalog'::pg_catalog.regnamespace AND op.oprname = '='
                         AND pg_catalog.current_setting('session_replication_role') <> 'replica'
                         AND pg_catalog.has_table_privilege(f.confrelid, 'SELECT')
                         AND (SELECT pg_catalog.count(*) = 4 AND pg_catalog.bool_and(t.tgenabled IN ('O', 'A'))
                              FROM pg_catalog.pg_trigger t WHERE t.tgconstraint = f.oid AND t.tgisinternal)
                       GROUP BY f.oid, f.confrelid, f.conkey
                       HAVING pg_catalog.count(*) = pg_catalog.cardinality(f.conkey)
                       ORDER BY f.oid
                   ) fk) AS foreign_keys
            FROM pg_catalog.unnest(ARRAY[%s]::text[]) WITH ORDINALITY AS r(name, position)
            LEFT JOIN pg_catalog.pg_class c ON c.oid = pg_catalog.to_regclass(r.name)
            LEFT JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
            ORDER BY r.position
            """;

    static List<Relation> read(Connection db, List<List<String>> names, boolean estimateDistinct, boolean division)
            throws SQLException {
        if (names.isEmpty()) {
            return List.of();
        }
        checkCancellation();
        int version = db.getMetaData().getDatabaseMajorVersion();
        String nullsEqual = version >= 15 ? "i.indnullsnotdistinct" : "false";
        String checks = division ? NUMERIC_CHECKS.formatted(version >= 18 ? "AND k.conenforced" : "") : "ARRAY[]::text[]";
        String parameters = String.join(", ", Collections.nCopies(names.size(), "?"));
        List<String> qualified = names.stream().map(name -> name.stream()
                .map(part -> "\"" + part.replace("\"", "\"\"") + "\"").collect(Collectors.joining("."))).toList();
        List<Relation> relations = new ArrayList<>();
        String estimates = estimateDistinct || division ? ESTIMATES.formatted(division ? SAMPLED_ZERO : "false") : "NULL";
        String metadata = METADATA.formatted(estimates, checks, nullsEqual, parameters);
        try (var statement = db.prepareStatement(metadata)) {
            statement.setQueryTimeout(15);
            for (int i = 0; i < qualified.size(); i++) {
                statement.setString(i + 1, qualified.get(i));
            }
            try (var rows = statement.executeQuery()) {
                for (int i = 0; i < names.size(); i++) {
                    checkCancellation();
                    if (!rows.next() || rows.getString("nspname") == null) {
                        throw new IllegalArgumentException("Таблица не найдена в search_path подключения — " + qualified.get(i));
                    }
                    relations.add(new Relation(rows.getLong("relation_id"), rows.getString("nspname"),
                            rows.getString("relname"), names.get(i).size() == 1,
                            rows.getBoolean("stable"), rows.getBoolean("builtin_count"), rows.getBoolean("hash_pressure"),
                            Set.of((String[]) rows.getArray("overloads").getArray()),
                            List.of((String[]) rows.getArray("btree_heads").getArray()),
                            decode(rows.getString("columns"), new TypeReference<>() {}),
                            decode(rows.getString("indexes"), new TypeReference<>() {}),
                            decode(rows.getString("foreign_keys"), new TypeReference<>() {}),
                            rows.getDouble("reltuples"), decode(rows.getString("estimates"), new TypeReference<>() {}),
                            List.of((String[]) rows.getArray("numeric_checks").getArray())));
                }
            }
        }
        return relations;
    }

    private static <T> List<T> decode(String value, TypeReference<List<T>> type) throws SQLException {
        try {
            return value == null ? List.of() : List.copyOf(JSON.readValue(value, type));
        } catch (JsonProcessingException e) {
            throw new SQLException("Не удалось прочитать описание столбцов и ключей PostgreSQL.", e);
        }
    }

    private static void checkCancellation() {
        if (Thread.currentThread().isInterrupted()) {
            throw new IllegalStateException("Анализ отменён.");
        }
    }
}

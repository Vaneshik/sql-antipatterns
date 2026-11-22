import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.vaneshik.sqlantipatterns.Analyzer;
import io.github.vaneshik.sqlantipatterns.PostgresSchema;
import java.sql.*;
import java.util.*;
import org.apache.calcite.jdbc.JavaTypeFactoryImpl;
import org.apache.calcite.util.ImmutableBitSet;

/** Isolated JDBC correctness probe. Never accepts a non-loopback JDBC endpoint. */
public class NotNullValidationProbe {
    static List<Map<String,Object>> query(Connection c, String sql, String... params) throws SQLException {
        try (var p=c.prepareStatement(sql)) {
            for (int i=0;i<params.length;i++) p.setString(i+1,params[i]);
            try (var rs=p.executeQuery()) {
                var out=new ArrayList<Map<String,Object>>(); var md=rs.getMetaData();
                while(rs.next()) { var row=new LinkedHashMap<String,Object>();
                    for(int i=1;i<=md.getColumnCount();i++) row.put(md.getColumnLabel(i),rs.getObject(i));
                    out.add(row);
                }
                return out;
            }
        }
    }
    static Map<String,Object> executeSnapshot(Connection c,String sql) throws SQLException {
        try (var s=c.createStatement();var rs=s.executeQuery(sql)) {
            var md=rs.getMetaData();var meta=new ArrayList<Map<String,Object>>();
            for(int i=1;i<=md.getColumnCount();i++) {
                var col=new LinkedHashMap<String,Object>();col.put("label",md.getColumnLabel(i));
                col.put("jdbcType",md.getColumnType(i));col.put("typeName",md.getColumnTypeName(i));
                col.put("precision",md.getPrecision(i));col.put("scale",md.getScale(i));
                col.put("nullable",md.isNullable(i));meta.add(col);
            }
            var rows=new ArrayList<List<Object>>();long nullRows=0;
            while(rs.next()) { var row=new ArrayList<Object>();for(int i=1;i<=md.getColumnCount();i++) row.add(rs.getObject(i));
                rows.add(row);if(row.getFirst()==null) nullRows++;
            }
            return Map.of("metadata",meta,"rows",rows,"rowCount",rows.size(),"nullCount",nullRows);
        }
    }
    static List<String> explain(Connection c,String sql)throws SQLException {
        try(var s=c.createStatement();var rs=s.executeQuery("EXPLAIN (COSTS OFF) "+sql)) {
            var lines=new ArrayList<String>();while(rs.next())lines.add(rs.getString(1));return lines;
        }
    }
    static Map<String,Object> inspect(Connection c,String name)throws Exception {
        String qualified="validation_probe."+name;
        String sql="SELECT DISTINCT k FROM "+qualified;
        var out=new LinkedHashMap<String,Object>();out.put("case",name);out.put("query",sql);
        out.put("attributes",query(c,"""
          SELECT a.attnum,a.attname,a.attnotnull
          FROM pg_catalog.pg_attribute a
          WHERE a.attrelid=pg_catalog.to_regclass(?) AND a.attnum>0 AND NOT a.attisdropped ORDER BY a.attnum
          """,qualified));
        out.put("constraints",query(c,"""
          SELECT p.oid,p.conname,p.contype,p.conkey::text AS conkey,p.convalidated,p.condeferrable,p.condeferred,
                 to_jsonb(p)->>'conenforced' AS conenforced
          FROM pg_catalog.pg_constraint p WHERE p.conrelid=pg_catalog.to_regclass(?) ORDER BY p.oid
          """,qualified));
        out.put("indexes",query(c,"""
          SELECT i.indexrelid,i.indrelid,i.indisunique,i.indisvalid,i.indisready,i.indimmediate,
                 i.indnullsnotdistinct,i.indnkeyatts,i.indkey::text
          FROM pg_catalog.pg_index i WHERE i.indrelid=pg_catalog.to_regclass(?) ORDER BY i.indexrelid
          """,qualified));
        var schema=PostgresSchema.load(c,sql);var table=schema.getSubSchema("validation_probe").getTable(name);
        var type=table.getRowType(new JavaTypeFactoryImpl());var fields=new ArrayList<Map<String,Object>>();
        for(var f:type.getFieldList())fields.add(Map.of("name",f.getName(),"type",f.getType().getFullTypeString(),"nullable",f.getType().isNullable()));
        out.put("loadedFields",fields);
        out.put("loadedKeys",table.getStatistic().getKeys().stream().map(ImmutableBitSet::asList).toList());
        out.put("loadedFirstColumnIsKey",table.getStatistic().isKey(ImmutableBitSet.of(0)));
        var advice=new Analyzer().analyze(sql,schema);
        var optimized=advice.optimized().sql().strip().replaceFirst(";$","");
        out.put("rules",advice.rules());out.put("properties",advice.properties());
        out.put("beforePlan",advice.plan());out.put("changed",advice.optimized().changed());
        out.put("optimizedSql",optimized);out.put("afterPlan",advice.optimized().plan());
        out.put("finalRules",advice.optimized().rules());out.put("finalProperties",advice.optimized().properties());
        out.put("original",executeSnapshot(c,sql));out.put("optimized",executeSnapshot(c,optimized));
        out.put("originalExplain",explain(c,sql));out.put("optimizedExplain",explain(c,optimized));
        String difference="SELECT count(*) AS differences FROM ((("+sql+") EXCEPT ALL ("+optimized+")) UNION ALL (("+optimized+") EXCEPT ALL ("+sql+"))) d";
        out.put("bagDifference",query(c,difference));out.put("runtimeStatus","executed");
        return out;
    }
    public static void main(String[] args)throws Exception {
        if(args.length!=2 || !args[0].matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/postgres\\?user=vkr005"))
            throw new IllegalArgumentException("Expected isolated loopback scratch JDBC URL and scratch data path");
        var all=new LinkedHashMap<String,Object>();all.put("probe","EXP-006-PG18-VALIDITY-ABLATION");
        try(var c=DriverManager.getConnection(args[0])) {
            var actual=query(c,"SELECT current_setting('data_directory') AS data_directory,current_setting('listen_addresses') AS listen_addresses,current_setting('port') AS port,version() AS version");
            if(!args[1].equals(actual.getFirst().get("data_directory")))throw new IllegalStateException("Endpoint is not this experiment's scratch cluster");
            all.put("server",actual);all.put("jdbcDriverVersion",c.getMetaData().getDriverVersion());
            c.setAutoCommit(false);
            try {
                try(var s=c.createStatement()) {s.execute("""
                    CREATE SCHEMA validation_probe;
                    CREATE TABLE validation_probe.valid_positive (k integer UNIQUE NOT NULL);
                    INSERT INTO validation_probe.valid_positive VALUES (1),(2);
                    CREATE TABLE validation_probe.nullable_negative (k integer UNIQUE);
                    INSERT INTO validation_probe.nullable_negative VALUES (NULL),(NULL);
                    CREATE TABLE validation_probe.not_valid_target (k integer UNIQUE);
                    INSERT INTO validation_probe.not_valid_target VALUES (NULL),(NULL);
                    """);}
                var save=c.setSavepoint("not_valid_setup");boolean supported=true;
                try(var s=c.createStatement()) {
                    s.execute("ALTER TABLE validation_probe.not_valid_target ADD CONSTRAINT k_nn NOT NULL k NOT VALID");
                    all.put("notValidSetup","supported");
                } catch(SQLException e) {
                    c.rollback(save);supported=false;
                    all.put("notValidSetup",Map.of("status","setup_unsupported_or_error","sqlState",e.getSQLState(),"message",e.getMessage()));
                }
                var cases=new ArrayList<Map<String,Object>>();
                cases.add(inspect(c,"valid_positive"));cases.add(inspect(c,"nullable_negative"));
                if(supported)cases.add(inspect(c,"not_valid_target"));
                all.put("cases",cases);all.put("runtimeCompleted",true);
            } finally {c.rollback();all.put("transactionRolledBack",true);}
        }
        System.out.println(new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(all));
    }
}

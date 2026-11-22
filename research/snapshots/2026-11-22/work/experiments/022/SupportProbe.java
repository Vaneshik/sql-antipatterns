import com.fasterxml.jackson.databind.*;
import io.github.vaneshik.sqlantipatterns.Analyzer;
import io.github.vaneshik.sqlantipatterns.PostgresSchema;
import java.sql.*;
import java.util.*;
import java.nio.file.*;
import org.apache.calcite.jdbc.JavaTypeFactoryImpl;
import org.apache.calcite.util.ImmutableBitSet;

/** Raw capture only: reads setup/query/table descriptors, never expected labels or outcomes. */
public class SupportProbe {
 static final ObjectMapper JSON=new ObjectMapper();
 static List<Map<String,Object>> query(Connection c,String sql,String...args)throws SQLException {
  try(var p=c.prepareStatement(sql)){p.setQueryTimeout(15);for(int i=0;i<args.length;i++)p.setString(i+1,args[i]);try(var rs=p.executeQuery()){
   var out=new ArrayList<Map<String,Object>>();var md=rs.getMetaData();while(rs.next()){var row=new LinkedHashMap<String,Object>();for(int i=1;i<=md.getColumnCount();i++)row.put(md.getColumnLabel(i),rs.getObject(i));out.add(row);}return out;}}
 }
 static Map<String,Object> snapshot(Connection c,String sql)throws SQLException {
  try(var s=c.createStatement()){s.setQueryTimeout(15);try(var rs=s.executeQuery(sql)){
   var md=rs.getMetaData();var meta=new ArrayList<Map<String,Object>>();for(int i=1;i<=md.getColumnCount();i++){var col=new LinkedHashMap<String,Object>();col.put("label",md.getColumnLabel(i));col.put("jdbcType",md.getColumnType(i));col.put("typeName",md.getColumnTypeName(i));col.put("precision",md.getPrecision(i));col.put("scale",md.getScale(i));col.put("nullable",md.isNullable(i));col.put("name",md.getColumnName(i));col.put("className",md.getColumnClassName(i));col.put("schema",md.getSchemaName(i));col.put("table",md.getTableName(i));col.put("catalog",md.getCatalogName(i));col.put("displaySize",md.getColumnDisplaySize(i));col.put("signed",md.isSigned(i));col.put("caseSensitive",md.isCaseSensitive(i));col.put("searchable",md.isSearchable(i));col.put("currency",md.isCurrency(i));col.put("autoIncrement",md.isAutoIncrement(i));col.put("readOnly",md.isReadOnly(i));col.put("writable",md.isWritable(i));col.put("definitelyWritable",md.isDefinitelyWritable(i));meta.add(col);}
   var rows=new ArrayList<List<Object>>();var nulls=new long[md.getColumnCount()];while(rs.next()){var row=new ArrayList<Object>();for(int i=1;i<=md.getColumnCount();i++){var value=rs.getObject(i);row.add(value);if(value==null)nulls[i-1]++;}rows.add(row);}return Map.of("rows",rows,"rowCount",rows.size(),"metadata",meta,"nullCountsByColumn",nulls);
  }}
 }
 static List<String> explain(Connection c,String sql)throws SQLException {try(var s=c.createStatement()){s.setQueryTimeout(15);try(var rs=s.executeQuery("EXPLAIN (COSTS OFF) "+sql)){var l=new ArrayList<String>();while(rs.next())l.add(rs.getString(1));return l;}}}
 static Map<String,Object> error(Throwable e){var x=new LinkedHashMap<String,Object>();x.put("class",e.getClass().getName());x.put("message",e.getMessage());if(e instanceof SQLException s)x.put("sqlState",s.getSQLState());x.put("stack",Arrays.stream(e.getStackTrace()).limit(10).map(Object::toString).toList());return x;}

 static Map<String,Object> phase(Connection c,String name,String sql,boolean plan)throws SQLException {
  var out=new LinkedHashMap<String,Object>();out.put("sql",sql);var sp=c.setSavepoint();
  try{out.put("result",plan?explain(c,sql):snapshot(c,sql));out.put("status","success");}catch(Exception e){out.put("status","error");out.put("error",error(e));}
  finally{c.rollback(sp);c.releaseSavepoint(sp);out.put("recovery",query(c,"SELECT 1 AS alive"));}return out;
 }
 static List<Map<String,Object>> catalog(Connection c,String table)throws SQLException {
  return query(c,"""
   SELECT i.indexrelid::bigint AS index_oid,i.indrelid::bigint AS relation_oid,
          ic.relname AS index_name,i.indisunique,i.indisvalid,i.indisready,i.indimmediate,
          i.indpred IS NULL AS full_index,i.indexprs IS NULL AS simple_columns,
          i.indnkeyatts,i.indnatts,i.indnullsnotdistinct,i.indislive,i.indcheckxmin,
          r.relkind,EXISTS(SELECT 1 FROM pg_catalog.pg_inherits h WHERE h.inhparent=r.oid OR h.inhrelid=r.oid) AS inherited,
          k.position::integer AS key_position,a.attnum,a.attname,a.attnotnull,a.attisdropped,
          a.atttypid::bigint AS type_oid,ty.typname,am.amname,ns.nspname AS opcnamespace,op.opcname,op.opcdefault,
          coll.collation_oid::bigint AS collation_oid,opt.index_option::integer AS index_option,
          co.oid::bigint AS constraint_oid,co.contype::text AS constraint_type,co.convalidated,co.condeferrable,co.condeferred,
          current_database() AS database_name,current_setting('server_version_num') AS server_version,pg_current_snapshot()::text AS snapshot
   FROM pg_catalog.pg_index i
   JOIN pg_catalog.pg_class r ON r.oid=i.indrelid
   JOIN pg_catalog.pg_class ic ON ic.oid=i.indexrelid
   JOIN pg_catalog.pg_am am ON am.oid=ic.relam
   CROSS JOIN LATERAL unnest(i.indkey) WITH ORDINALITY k(attnum,position)
   CROSS JOIN LATERAL unnest(i.indclass) WITH ORDINALITY oc(opclass,position)
   CROSS JOIN LATERAL unnest(i.indcollation) WITH ORDINALITY coll(collation_oid,position)
   CROSS JOIN LATERAL unnest(i.indoption) WITH ORDINALITY opt(index_option,position)
   LEFT JOIN pg_catalog.pg_attribute a ON a.attrelid=i.indrelid AND a.attnum=k.attnum
   LEFT JOIN pg_catalog.pg_type ty ON ty.oid=a.atttypid
   JOIN pg_catalog.pg_opclass op ON op.oid=oc.opclass
   JOIN pg_catalog.pg_namespace ns ON ns.oid=op.opcnamespace
   LEFT JOIN pg_catalog.pg_constraint co ON co.conindid=i.indexrelid AND co.conrelid=i.indrelid
   WHERE i.indrelid=pg_catalog.to_regclass(?) AND k.position=oc.position AND k.position=coll.position AND k.position=opt.position
   ORDER BY i.indexrelid,k.position
   """,table);
 }
 public static void main(String[] args)throws Exception {
  if(args.length!=4||!args[2].matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/postgres\\?user=vkr022"))throw new IllegalArgumentException("scratch loopback only");
  var out=new LinkedHashMap<String,Object>();out.put("experiment","EXP-022-STAGE0");out.put("case",args[1]);String current="input";
  try {
   var corpus=JSON.readTree(Path.of(args[0]).toFile());JsonNode spec=null;for(var node:corpus.path("cases"))if(node.path("id").asText().equals(args[1]))spec=node;if(spec==null)throw new IllegalArgumentException("unknowncase");
   String sql=spec.path("query").asText();out.put("query",sql);out.put("arm",spec.path("arm").asText());
   try(var c=DriverManager.getConnection(args[2])){
    out.put("server",query(c,"SELECT current_setting('data_directory') AS data_directory,current_setting('listen_addresses') AS listen_addresses,current_setting('port') AS port,version() AS version"));
    if(!args[3].equals(((List<Map<String,Object>>)out.get("server")).getFirst().get("data_directory")))throw new IllegalStateException("Wrong scratch cluster");
    out.put("jdbcDriverVersion",c.getMetaData().getDriverVersion());c.setAutoCommit(false);
    try{
     current="setup";try(var s=c.createStatement()){s.setQueryTimeout(15);s.execute("SET LOCAL statement_timeout='15s'");for(var stmt:spec.path("setup_sql"))s.execute(stmt.asText());}out.put("setupStatus","success");
     current="catalog_and_loader";var schema=PostgresSchema.load(c,sql);var loaded=new ArrayList<Map<String,Object>>();
     for(var t:spec.path("tables")){
      String sn=t.path("schema").asText(),tn=t.path("name").asText(),qn=sn+"."+tn;var m=new LinkedHashMap<String,Object>();m.put("schema",sn);m.put("table",tn);
      m.put("binding",query(c,"SELECT pg_catalog.to_regclass(?)::oid::bigint AS oid,current_database() AS database,current_setting('search_path') AS search_path",qn));
      m.put("attributes",query(c,"SELECT attnum,attname,attnotnull,atttypid::bigint AS type_oid FROM pg_catalog.pg_attribute WHERE attrelid=pg_catalog.to_regclass(?) AND attnum>0 AND NOT attisdropped ORDER BY attnum",qn));
      m.put("constraints",query(c,"SELECT oid::bigint,conname,contype::text,conkey::text,convalidated,condeferrable,condeferred,to_jsonb(p)->>'conenforced' AS conenforced FROM pg_catalog.pg_constraint p WHERE conrelid=pg_catalog.to_regclass(?) ORDER BY oid",qn));
      m.put("indexEvidence",catalog(c,qn));var table=schema.getSubSchema(sn).getTable(tn);var fields=new ArrayList<Map<String,Object>>();for(var f:table.getRowType(new JavaTypeFactoryImpl()).getFieldList())fields.add(Map.of("name",f.getName(),"type",f.getType().getFullTypeString(),"nullable",f.getType().isNullable()));m.put("fields",fields);m.put("keys",table.getStatistic().getKeys().stream().map(ImmutableBitSet::asList).toList());loaded.add(m);
     }out.put("loadedMetadata",loaded);
     current="analyzer";var advice=new Analyzer().analyze(sql,schema);out.put("initialRules",advice.rules());out.put("initialProperties",advice.properties());out.put("initialPlan",advice.plan());out.put("initialTree",advice.tree());out.put("finalRules",advice.optimized().rules());out.put("finalProperties",advice.optimized().properties());out.put("finalPlan",advice.optimized().plan());out.put("finalTree",advice.optimized().tree());out.put("changed",advice.optimized().changed());String emitted=advice.optimized().sql().strip().replaceFirst(";$","");out.put("emittedSql",emitted);out.put("analyzerStatus","success");
     current="oracles";var variants=new LinkedHashMap<String,Object>();variants.put("originalExplain",phase(c,"originalExplain",sql,true));variants.put("original",phase(c,"original",sql,false));variants.put("actualEmittedExplain",phase(c,"actualEmittedExplain",emitted,true));variants.put("actualEmitted",phase(c,"actualEmitted",emitted,false));String mutant=spec.path("mutant_sql").asText();variants.put("authoredMutant",phase(c,"authoredMutant",mutant,false));out.put("variants",variants);
     String diff="SELECT count(*) AS differences FROM ((("+sql+") EXCEPT ALL ("+emitted+")) UNION ALL (("+emitted+") EXCEPT ALL ("+sql+"))) d";
     out.put("actualBagOracle",phase(c,"actualBag",diff,false));String mdiff="SELECT count(*) AS differences FROM ((("+sql+") EXCEPT ALL ("+mutant+")) UNION ALL (("+mutant+") EXCEPT ALL ("+sql+"))) d";out.put("mutantBagOracle",phase(c,"mutantBag",mdiff,false));out.put("captureStatus","completed");
    }finally{c.rollback();out.put("transactionRolledBack",true);}
   }
  }catch(Exception e){out.put("captureStatus","error");out.put("errorPhase",current);out.put("error",error(e));}
  System.out.println(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out));
 }
}

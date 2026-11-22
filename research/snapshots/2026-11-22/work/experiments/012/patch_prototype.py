from pathlib import Path
import difflib,hashlib,json,datetime
p=Path(__file__).parent;src=p/'demo-copy/src/main/java/io/github/vaneshik/sqlantipatterns';base=Path('sql-antipatterns-source/demo/src/main/java/io/github/vaneshik/sqlantipatterns')
f=src/'PostgresSchema.java';s=f.read_text().replace('import java.util.List;','import java.util.List;\nimport java.util.Map;\nimport java.util.LinkedHashMap;')
s=s.replace('Set<List<String>> tables = new LinkedHashSet<>();','''if (connection.getMetaData().getDatabaseMajorVersion() != 18) {
            throw new IllegalArgumentException("EXP012 supports PostgreSQL18 only.");
        }
        Set<List<String>> tables = new LinkedHashSet<>();
        int[] selects = {0};''')
s=s.replace('if (call instanceof SqlWith) {','''if (call instanceof SqlJoin) {
                    throw new IllegalArgumentException("EXP012 single-table scope rejects joins.");
                }
                if (call instanceof SqlWith) {''')
s=s.replace('collectTables(select.getFrom(), tables);','''if (++selects[0] > 1) {
                        throw new IllegalArgumentException("EXP012 rejects nested or set-operation SELECTs.");
                    }
                    collectTables(select.getFrom(), tables);''')
s=s.replace('SchemaPlus root = Frameworks.createRootSchema(true);','''if (selects[0] != 1 || tables.size() != 1 || tables.iterator().next().size() != 2) {
            throw new IllegalArgumentException("EXP012 requires one explicitly schema-qualified base table.");
        }
        SchemaPlus root = Frameworks.createRootSchema(true);''')
a=s.index('            var table = new AbstractTable() {');b=s.index('            SchemaPlus schema =',a)
s=s[:a]+'''            var conditional = conditionalMetadata(connection, oid, List.of(schemaName, tableName), columns);
            var table = new ExperimentalTable(columns, keys, conditional);
'''+s[b:]
point='    private static void collectTables('
insert='''    // Research-only sidecar. Does not declare nullable UNIQUE as a Calcite strict key.
    public record ConditionalKey(long indexOid, int attributeNumber, int compactPosition,
                                 String columnName, String database, String serverVersion,
                                 String snapshot, String opclass) {}
    public record ConditionalMetadata(List<String> qualifiedName, long relationOid,
                                      List<ConditionalKey> keys, List<Map<String, Object>> audit) {}

    private static final class ExperimentalTable extends AbstractTable {
        private final List<Column> columns;
        private final List<ImmutableBitSet> strictKeys;
        private final ConditionalMetadata conditional;
        ExperimentalTable(List<Column> columns, List<ImmutableBitSet> strictKeys,
                          ConditionalMetadata conditional) {
            this.columns = List.copyOf(columns);
            this.strictKeys = List.copyOf(strictKeys);
            this.conditional = conditional;
        }
        @Override public RelDataType getRowType(RelDataTypeFactory factory) {
            var builder = factory.builder();
            for (Column column : columns) {
                builder.add(column.name(), column.type(factory)).nullable(!column.notNull());
            }
            return builder.build();
        }
        @Override public Statistic getStatistic() {
            return Statistics.of(null, strictKeys, List.of(), List.of());
        }
        @Override public <T> T unwrap(Class<T> type) {
            return type == ConditionalMetadata.class ? type.cast(conditional) : super.unwrap(type);
        }
    }

    private static ConditionalMetadata conditionalMetadata(Connection connection, long oid,
            List<String> qualifiedName, List<Column> columns) throws SQLException {
        var keys = new ArrayList<ConditionalKey>();
        var audit = new ArrayList<Map<String, Object>>();
        try (var statement = connection.prepareStatement("""
                SELECT i.indexrelid, i.indisvalid, i.indisready, i.indimmediate,
                       i.indpred IS NULL AS full_index, i.indexprs IS NULL AS simple_columns,
                       i.indnkeyatts, i.indnatts, i.indnullsnotdistinct, i.indislive, i.indcheckxmin,
                       c.relkind, EXISTS (SELECT 1 FROM pg_catalog.pg_inherits h
                           WHERE h.inhparent=i.indrelid OR h.inhrelid=i.indrelid) AS inherited,
                       a.attnum, a.attname, a.attnotnull, a.attisdropped,
                       am.amname, opn.nspname AS opcnamespace, op.opcname, op.opcdefault,
                       coll.collation_oid, opt.index_option, current_database() AS database_name,
                       current_setting('server_version_num') AS server_version,
                       pg_current_snapshot()::text AS snapshot
                FROM pg_catalog.pg_index i
                JOIN pg_catalog.pg_class c ON c.oid=i.indrelid
                JOIN pg_catalog.pg_class ic ON ic.oid=i.indexrelid
                JOIN pg_catalog.pg_am am ON am.oid=ic.relam
                CROSS JOIN LATERAL unnest(i.indkey) WITH ORDINALITY k(attnum, position)
                CROSS JOIN LATERAL unnest(i.indclass) WITH ORDINALITY opc(opclass, position)
                CROSS JOIN LATERAL unnest(i.indcollation) WITH ORDINALITY coll(collation_oid, position)
                CROSS JOIN LATERAL unnest(i.indoption) WITH ORDINALITY opt(index_option, position)
                LEFT JOIN pg_catalog.pg_attribute a ON a.attrelid=i.indrelid AND a.attnum=k.attnum
                JOIN pg_catalog.pg_opclass op ON op.oid=opc.opclass
                JOIN pg_catalog.pg_namespace opn ON opn.oid=op.opcnamespace
                WHERE i.indrelid=? AND i.indisunique AND k.position=1 AND opc.position=1
                  AND coll.position=1 AND opt.position=1
                ORDER BY i.indexrelid
                """)) {
            statement.setQueryTimeout(15);
            statement.setLong(1, oid);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    var md = result.getMetaData();
                    for (int i=1; i<=md.getColumnCount(); i++) item.put(md.getColumnLabel(i), result.getObject(i));
                    var reasons = new ArrayList<String>();
                    if (!result.getBoolean("indisvalid")) reasons.add("invalid_index");
                    if (!result.getBoolean("indisready")) reasons.add("not_ready");
                    if (!result.getBoolean("indimmediate")) reasons.add("not_immediate");
                    if (!result.getBoolean("full_index")) reasons.add("partial_index");
                    if (!result.getBoolean("simple_columns")) reasons.add("expression_index");
                    if (result.getInt("indnkeyatts")!=1 || result.getInt("indnatts")!=1) reasons.add("not_single_key_no_include");
                    if (result.getBoolean("indnullsnotdistinct")) reasons.add("not_ordinary_nulls_distinct");
                    if (!result.getBoolean("indislive") || result.getBoolean("indcheckxmin")) reasons.add("index_visibility_scope");
                    if (!"r".equals(result.getString("relkind")) || result.getBoolean("inherited")) reasons.add("relation_scope");
                    if (!"btree".equals(result.getString("amname")) || !"pg_catalog".equals(result.getString("opcnamespace"))
                            || !"int4_ops".equals(result.getString("opcname")) || !result.getBoolean("opcdefault")
                            || result.getLong("collation_oid")!=0 || result.getInt("index_option")!=0) reasons.add("operator_scope");
                    int attnum=result.getInt("attnum");
                    int position=-1;
                    for (int i=0;i<columns.size();i++) if (columns.get(i).number()==attnum) position=i;
                    if (position<0 || result.getBoolean("attisdropped")) reasons.add("column_mapping");
                    if (position>=0) {
                        Column col=columns.get(position);
                        if (!col.name().equals(result.getString("attname")) || col.notNull()!=result.getBoolean("attnotnull")) {
                            throw new SQLException("EXP012 catalog/column mapping changed");
                        }
                        if (!"int4".equals(col.postgresType())) reasons.add("type_scope");
                        if (col.notNull()) reasons.add("not_nullable_sidecar_candidate");
                    }
                    item.put("rejections", reasons);
                    item.put("accepted", reasons.isEmpty());
                    item.put("qualifiedName", qualifiedName);
                    item.put("relationOid", oid);
                    audit.add(item);
                    if (reasons.isEmpty()) keys.add(new ConditionalKey(result.getLong("indexrelid"), attnum,
                            position, result.getString("attname"), result.getString("database_name"),
                            result.getString("server_version"), result.getString("snapshot"), result.getString("opcname")));
                }
            }
        }
        return new ConditionalMetadata(List.copyOf(qualifiedName), oid, List.copyOf(keys), List.copyOf(audit));
    }

'''
assert point in s;s=s.replace(point,insert+point);f.write_text(s)
f=src/'PropertyAnalysis.java';s=f.read_text();old='''                    "nullable_unique", List.of()));''';new='''                    "nullable_unique", conditionalKeys(scan, name),
                    "experimental_provenance", conditionalProvenance(scan, name)));''';assert old in s;s=s.replace(old,new)
point='    private static void export('
helper='''    private static PostgresSchema.ConditionalMetadata conditionalMetadata(TableScan scan, List<String> name) {
        var metadata=scan.getTable().unwrap(PostgresSchema.ConditionalMetadata.class);
        if (metadata!=null && !metadata.qualifiedName().equals(name)) {
            throw new IllegalArgumentException("EXP012 qualified relation identity mismatch");
        }
        return metadata;
    }
    private static List<List<Integer>> conditionalKeys(TableScan scan, List<String> name) {
        var metadata=conditionalMetadata(scan,name);
        return metadata==null ? List.of() : metadata.keys().stream()
                .map(key -> List.of(key.compactPosition())).toList();
    }
    private static Object conditionalProvenance(TableScan scan, List<String> name) {
        var metadata=conditionalMetadata(scan,name);
        return metadata==null ? Map.of() : metadata;
    }

''';s=s.replace(point,helper+point)
point='''        Process process = null;''';dump='''        String captureDirectory = System.getProperty("vkr012.profileDir");
        if (captureDirectory != null) {
            try {
                Files.createDirectories(Path.of(captureDirectory));
                JSON.writeValue(Files.createTempFile(Path.of(captureDirectory), "actual-request-", ".json").toFile(), request);
            } catch (IOException e) { throw new IllegalStateException("EXP012 cannot save actual profile", e); }
        }
''';assert point in s;s=s.replace(point,dump+point);f.write_text(s)
manifest={'source_commit':'7924e9dbd3fd9c8572492f7208144d6aec8e822d','pre_runtime':True,'recorded_at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'changed_files':[]}
for name in ['PostgresSchema.java','PropertyAnalysis.java']:
 original=(base/name).read_text();patched=(src/name).read_text();diff=''.join(difflib.unified_diff(original.splitlines(True),patched.splitlines(True),fromfile='a/src/main/java/io/github/vaneshik/sqlantipatterns/'+name,tofile='b/src/main/java/io/github/vaneshik/sqlantipatterns/'+name));(p/(name+'.patch')).write_text(diff);manifest['changed_files'].append({'path':name,'original_sha256':hashlib.sha256(original.encode()).hexdigest(),'experimental_sha256':hashlib.sha256(patched.encode()).hexdigest(),'patch_sha256':hashlib.sha256(diff.encode()).hexdigest()})
(p/'patch-freeze.json').write_text(json.dumps(manifest,indent=2)+'\n');print('two-file patch frozen, worker untouched')

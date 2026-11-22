from pathlib import Path
import json,hashlib,difflib,datetime
P=Path(__file__).parent;B=Path('sql-antipatterns-source/demo');J=Path('src/main/java/io/github/vaneshik/sqlantipatterns');R=Path('src/main/resources/analysis')
# Capture actual request object identically in stock and patched. No model/request mutation.
base=(B/J/'PropertyAnalysis.java').read_text();capture='''        String captureDirectory=System.getProperty("vkr017.requestDir");
        if (captureDirectory!=null) {
            try {
                Files.createDirectories(Path.of(captureDirectory));
                JSON.writeValue(Path.of(captureDirectory,String.format("request-%03d.json",CAPTURE_SEQUENCE.getAndIncrement())).toFile(),request);
            } catch (IOException failure) { throw new IllegalStateException("EXP017 actual-request capture failed",failure); }
        }
''';base=base.replace('    private static final Path WORKER = extractWorker();','    private static final Path WORKER = extractWorker();\n    private static final java.util.concurrent.atomic.AtomicInteger CAPTURE_SEQUENCE=new java.util.concurrent.atomic.AtomicInteger();');base=base.replace('        Process process = null;',capture+'        Process process = null;')
for arm in ['stock','patched']:(P/arm/J/'PropertyAnalysis.java').write_text(base)
# Actual JDBC binding carrier and normalization cache. Original columns/keys queries unchanged.
f=P/'patched'/J/'PostgresSchema.java';s=f.read_text().replace('import java.util.List;','import java.util.List;\nimport java.util.Map;\nimport java.util.LinkedHashMap;\nimport java.util.UUID;')
s=s.replace('        for (List<String> name : tables) {','''        String loadScope=UUID.randomUUID().toString();String database,serverVersion,snapshot;int backendPid;
        try (var statement=connection.createStatement()) {
            statement.setQueryTimeout(15);
            try(var result=statement.executeQuery("SELECT current_database(),current_setting('server_version_num'),pg_backend_pid(),pg_current_snapshot()::text")) {
                result.next();database=result.getString(1);serverVersion=result.getString(2);backendPid=result.getInt(3);snapshot=result.getString(4);
            }
        }
        Map<Long,BindingTable> resolved=new LinkedHashMap<>();
        for (List<String> name : tables) {''')
a=s.index('            var table = new AbstractTable() {');b=s.index('            SchemaPlus schema =',a)
s=s[:a]+'''            var columnsBinding=columns.stream().map(c -> new ColumnBinding(c.number(),c.name(),c.postgresType(),c.modifier(),c.notNull())).toList();
            var binding=new RelationBinding(loadScope,database,serverVersion,backendPid,snapshot,oid,
                    List.of(schemaName,tableName),List.of(List.copyOf(name)),columnsBinding);
            BindingTable table=resolved.get(oid);
            if (table==null) { table=new BindingTable(columns,keys,binding);resolved.put(oid,table); }
            else {
                if (!table.binding.resolvedName().equals(binding.resolvedName()) || !table.binding.columns().equals(binding.columns()) || !table.keys.equals(keys)) {
                    throw new SQLException("EXP017 conflicting resolved binding/column/key metadata");
                }
                table.addSpelling(name);
            }
'''+s[b:]
point='    private static void collectTables('
helper='''    public record ColumnBinding(int attributeNumber,String name,String postgresType,int modifier,boolean notNull) {}
    public record RelationBinding(String loadScope,String database,String serverVersion,int backendPid,String snapshot,
            long relationOid,List<String> resolvedName,List<List<String>> requestedSpellings,List<ColumnBinding> columns) {
        public RelDataType expectedRowType(RelDataTypeFactory factory) {
            var builder=factory.builder();
            for (ColumnBinding c:columns) builder.add(c.name(),new Column(c.name(),c.postgresType(),c.notNull(),c.attributeNumber(),c.modifier()).type(factory)).nullable(!c.notNull());
            return builder.build();
        }
    }
    private static final class BindingTable extends AbstractTable {
        final List<Column> columns;final List<ImmutableBitSet> keys;RelationBinding binding;
        BindingTable(List<Column> columns,List<ImmutableBitSet> keys,RelationBinding binding) { this.columns=List.copyOf(columns);this.keys=List.copyOf(keys);this.binding=binding; }
        void addSpelling(List<String> spelling) {
            var spellings=new ArrayList<>(binding.requestedSpellings());if (!spellings.contains(spelling)) spellings.add(List.copyOf(spelling));
            binding=new RelationBinding(binding.loadScope(),binding.database(),binding.serverVersion(),binding.backendPid(),binding.snapshot(),binding.relationOid(),binding.resolvedName(),List.copyOf(spellings),binding.columns());
        }
        @Override public RelDataType getRowType(RelDataTypeFactory factory) {
            var builder=factory.builder();for(Column c:columns) builder.add(c.name(),c.type(factory)).nullable(!c.notNull());return builder.build();
        }
        @Override public Statistic getStatistic() { return Statistics.of(null,keys,List.of(),List.of()); }
        @Override public <T> T unwrap(Class<T> type) { return type==RelationBinding.class ? type.cast(binding) : super.unwrap(type); }
    }

''';assert point in s;s=s.replace(point,helper+point);f.write_text(s)
# Paired exporter registry uses actual binding, not object identity/spelling/basename.
f=P/'patched'/J/'PropertyAnalysis.java';s=f.read_text().replace('        export(plan, nodes, schema);','        export(plan, nodes, schema, new RelationRegistry());').replace('private static void export(RelNode rel, Map<String, Object> nodes, Map<String, Object> schema)','private static void export(RelNode rel, Map<String, Object> nodes, Map<String, Object> schema, RelationRegistry registry)').replace('export(input, nodes, schema)','export(input, nodes, schema, registry)')
a=s.index('            List<ImmutableBitSet> keys = scan.getTable().getKeys();');b=s.index('\n        }',a)
s=s[:a]+'''            List<ImmutableBitSet> keys = scan.getTable().getKeys();
            List<List<Integer>> strict=keys==null ? List.of() : keys.stream()
                    .filter(key -> key.stream().allMatch(index -> !scan.getRowType().getFieldList().get(index).getType().isNullable())).map(ImmutableBitSet::asList).toList();
            @SuppressWarnings("unchecked") var fields=(List<Map<String,Object>>)node.get("fields");
            var registered=registry.bind(scan,fields,strict,schema);var binding=registered.binding();
            node.put("relation_id",registered.id());node.put("resolved_table",binding.resolvedName());
            node.put("binding_scope",binding.loadScope());node.put("relation_oid",binding.relationOid());node.put("database",binding.database());
'''+s[b:]
point='    private static void export('
helper='''    private record Registered(String id,PostgresSchema.RelationBinding binding,List<Map<String,Object>> fields,List<List<Integer>> strict) {}
    private static final class RelationRegistry {
        private final Map<Long,Registered> byOid=new LinkedHashMap<>();
        private final Map<List<String>,Long> byName=new LinkedHashMap<>();
        private String scope,database;
        Registered bind(TableScan scan,List<Map<String,Object>> fields,List<List<Integer>> strict,Map<String,Object> schema) {
            var binding=scan.getTable().unwrap(PostgresSchema.RelationBinding.class);
            if (binding==null) throw new IllegalArgumentException("EXP017 missing actual PostgreSQL relation binding");
            if (!binding.expectedRowType(scan.getCluster().getTypeFactory()).getFullTypeString().equals(scan.getRowType().getFullTypeString())) throw new IllegalArgumentException("EXP017 binding/scan column shape mismatch");
            if (scope==null) { scope=binding.loadScope();database=binding.database(); }
            if (!scope.equals(binding.loadScope()) || !database.equals(binding.database())) throw new IllegalArgumentException("EXP017 mixed binding contexts");
            Long previousOid=byName.putIfAbsent(binding.resolvedName(),binding.relationOid());
            if (previousOid!=null && previousOid!=binding.relationOid()) throw new IllegalArgumentException("EXP017 conflicting tuple/OID binding");
            Registered old=byOid.get(binding.relationOid());
            if (old!=null) {
                if (!old.binding().resolvedName().equals(binding.resolvedName()) || !old.binding().columns().equals(binding.columns()) || !old.fields().equals(fields) || !old.strict().equals(strict)) throw new IllegalArgumentException("EXP017 conflicting registry identity/shape/keys");
                return old;
            }
            String id="relation-"+byOid.size();var registered=new Registered(id,binding,List.copyOf(fields),List.copyOf(strict));byOid.put(binding.relationOid(),registered);
            var identity=new LinkedHashMap<String,Object>();identity.put("relation_id",id);identity.put("binding_scope",binding.loadScope());identity.put("database",binding.database());
            identity.put("resolved_name",binding.resolvedName());identity.put("relation_oid",binding.relationOid());identity.put("fields",fields);identity.put("columns",binding.columns());
            identity.put("requested_spellings",binding.requestedSpellings());identity.put("server_version",binding.serverVersion());identity.put("backend_pid",binding.backendPid());identity.put("snapshot",binding.snapshot());
            schema.put(id,Map.of("strict",strict,"nullable_unique",List.of(),"identity",identity));return registered;
        }
    }

''';assert point in s;s=s.replace(point,helper+point);f.write_text(s)
# Worker relation binding validation, preserving all original occurrence variable construction.
f=P/'patched'/R/'symbolic.py';s=f.read_text();point='class Symbolic:'
helper='''def validate_relation_identity(nodes, root, profile):
    seen = set()
    by_binding, by_name = {}, {}
    def reject(reason):
        raise Unsupported("EXP017 identity: " + reason)
    def visit(node_id):
        if node_id in seen:
            return
        seen.add(node_id)
        node = nodes[str(node_id)]
        if node["kind"].endswith("TableScan"):
            relation = node.get("relation_id")
            if not isinstance(relation, str) or relation not in profile:
                reject("missing registered relation_id")
            spec = profile[relation]
            identity = spec.get("identity")
            if not isinstance(identity, dict) or identity.get("relation_id") != relation:
                reject("missing/conflicting registry entry")
            scope, database = identity.get("binding_scope"), identity.get("database")
            oid, name = identity.get("relation_oid"), identity.get("resolved_name")
            if not isinstance(scope, str) or not scope or not isinstance(database, str) or not database or type(oid) is not int or oid <= 0:
                reject("invalid local binding context")
            if not isinstance(name, list) or len(name) != 2 or not all(isinstance(x, str) for x in name):
                reject("invalid resolved component tuple")
            if (node.get("binding_scope"), node.get("database"), node.get("relation_oid"), node.get("resolved_table")) != (scope, database, oid, name):
                reject("scan/registry binding conflict")
            fields, columns = identity.get("fields"), identity.get("columns")
            if fields != node.get("fields") or not isinstance(columns, list) or len(columns) != len(fields):
                reject("scan/registry column shape conflict")
            for i, column in enumerate(columns):
                if column.get("name") != fields[i]["name"] or column.get("notNull") != (not fields[i]["nullable"]):
                    reject("catalog/field shape conflict")
            for category in ["strict", "nullable_unique"]:
                if not isinstance(spec.get(category), list):
                    reject("key profile shape")
                for key in spec[category]:
                    if not isinstance(key, list) or not key or any(type(i) is not int or i < 0 or i >= len(fields) for i in key):
                        reject("key column shape")
            binding_key = (scope, database, oid)
            name_key = (scope, database, tuple(name))
            if binding_key in by_binding and by_binding[binding_key] != relation:
                reject("split actual binding identity")
            if name_key in by_name and by_name[name_key] != (oid, relation):
                reject("conflicting resolved tuple identity")
            by_binding[binding_key] = relation
            by_name[name_key] = (oid, relation)
        for child in node["inputs"]:
            visit(child)
    visit(root)


''';assert point in s;s=s.replace(point,helper+point).replace('        validate_fragment(self.nodes, self.root)','        validate_fragment(self.nodes, self.root)\n        validate_relation_identity(self.nodes, self.root, self.profile)').replace('            table = node["table"][-1]','            table = node["relation_id"]');f.write_text(s)
manifest={'pre_runtime':True,'at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'stock_captureonly':True,'arms':{}}
for arm in ['stock','patched']:
 changed=[]
 for file in sorted((B/'src/main').rglob('*')):
  if not file.is_file():continue
  rel=file.relative_to(B);old=file.read_bytes();new=(P/arm/rel).read_bytes()
  if old!=new:
   diff=''.join(difflib.unified_diff(old.decode().splitlines(True),new.decode().splitlines(True),fromfile='pinned/'+str(rel),tofile=arm+'/'+str(rel)));name=arm+'-'+file.name+'.patch';(P/name).write_text(diff);changed.append({'path':str(rel),'source_sha256':hashlib.sha256(new).hexdigest(),'diff':name,'diff_sha256':hashlib.sha256(diff.encode()).hexdigest()})
 manifest['arms'][arm]=changed
(P/'patch-freeze.json').write_text(json.dumps(manifest,indent=2)+'\n');print('paired identity patch andcapture-only stock frozen')

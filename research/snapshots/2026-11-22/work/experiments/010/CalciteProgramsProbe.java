import com.fasterxml.jackson.databind.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import org.apache.calcite.avatica.util.*;
import org.apache.calcite.plan.*;
import org.apache.calcite.plan.hep.*;
import org.apache.calcite.rel.*;
import org.apache.calcite.rel.core.*;
import org.apache.calcite.rel.metadata.*;
import org.apache.calcite.rel.rules.CoreRules;
import org.apache.calcite.rel.type.*;
import org.apache.calcite.schema.*;
import org.apache.calcite.schema.impl.*;
import org.apache.calcite.sql.*;
import org.apache.calcite.sql.parser.*;
import org.apache.calcite.sql.type.*;
import org.apache.calcite.sql2rel.*;
import org.apache.calcite.tools.*;
import org.apache.calcite.util.ImmutableBitSet;

/** Bounded Calcite plan experiment; no Analyzer, solver, JDBC or row execution. */
public class CalciteProgramsProbe {
 static final ObjectMapper JSON=new ObjectMapper();
 static String hash(Path p)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p)));}
 static List<List<Integer>> keys(Set<ImmutableBitSet> ks){return ks==null?null:ks.stream().map(ImmutableBitSet::asList).sorted(Comparator.comparing(Object::toString)).toList();}
 static Map<String,Object> metadata(RelNode root){var out=new LinkedHashMap<String,Object>();var nodes=new ArrayList<Map<String,Object>>();var seen=new HashSet<Integer>();walk(root,nodes,seen);out.put("nodes",nodes);return out;}
 static void walk(RelNode n,List<Map<String,Object>> nodes,Set<Integer> seen){if(!seen.add(n.getId()))return;var x=new LinkedHashMap<String,Object>();x.put("id",n.getId());x.put("type",n.getRelTypeName());x.put("rowType",n.getRowType().getFullTypeString());x.put("fields",n.getRowType().getFieldNames());try{var mq=n.getCluster().getMetadataQuery();x.put("allColumnsUnique",mq.areColumnsUnique(n,ImmutableBitSet.range(n.getRowType().getFieldCount())));x.put("uniqueKeys",keys(mq.getUniqueKeys(n)));x.put("predicates",mq.getPulledUpPredicates(n).pulledUpPredicates.stream().map(Object::toString).toList());if(n instanceof Aggregate a){x.put("groupSet",a.getGroupSet().asList());x.put("inputGroupColumnsUnique",mq.areColumnsUnique(a.getInput(),a.getGroupSet()));x.put("aggCalls",a.getAggCallList().stream().map(Object::toString).toList());}if(n instanceof Union u)x.put("all",u.all);if(n instanceof Project p)x.put("projects",p.getProjects().stream().map(Object::toString).toList());}catch(Exception e){x.put("metadataError",e.toString());}nodes.add(x);for(var input:n.getInputs())walk(input,nodes,seen);}
 static class Events implements RelOptListener {
  List<Map<String,Object>> attempts=new ArrayList<>(),productions=new ArrayList<>();
  public void ruleAttempted(RuleAttemptedEvent e){var x=new LinkedHashMap<String,Object>();x.put("rule",e.getRuleCall().getRule().toString());x.put("before",e.isBefore());x.put("matchedRootType",e.getRuleCall().rels[0].getRelTypeName());attempts.add(x);}
  public void ruleProductionSucceeded(RuleProductionEvent e){var x=new LinkedHashMap<String,Object>();x.put("rule",e.getRuleCall().getRule().toString());x.put("beforeRegistration",e.isBefore());x.put("matchedPlan",RelOptUtil.toString(e.getRuleCall().rels[0]));x.put("producedPlan",RelOptUtil.toString(e.getRel()));productions.add(x);}
  public void relEquivalenceFound(RelEquivalenceEvent e){}public void relDiscarded(RelDiscardedEvent e){}public void relChosen(RelChosenEvent e){}
 }
 public static void main(String[] args)throws Exception {
  var out=new LinkedHashMap<String,Object>();out.put("case",args[0]);out.put("program",args[1]);String phase="input";
  try {
   var cfg=JSON.readTree(Path.of("programs-frozen.json").toFile());var freeze=JSON.readTree(Path.of("freeze.json").toFile());if(!hash(Path.of("programs-frozen.json")).equals(freeze.path("program_sha256").asText()))throw new IllegalStateException("frozen program hash mismatch");out.put("programsSha256",hash(Path.of("programs-frozen.json")));
   JsonNode program=null;for(var p:cfg.path("programs"))if(p.path("id").asText().equals(args[1]))program=p;if(program==null)throw new IllegalArgumentException("program not declared");
   var baseline=JSON.readTree(Path.of("/baseline/"+args[0]+".json").toFile());String sql=baseline.path("query").asText();out.put("sql",sql);out.put("baselineSha256",hash(Path.of("/baseline/"+args[0]+".json")));
   Path binary=Path.of(RelNode.class.getProtectionDomain().getCodeSource().getLocation().toURI());out.put("calciteBinaryPath",binary.toString());out.put("calciteBinarySha256",hash(binary));if(!binary.getFileName().toString().equals("calcite-core-1.42.0.jar"))throw new IllegalStateException("wrong Calcite binary");
   phase="schema";SchemaPlus schema=Frameworks.createRootSchema(true);var parity=new ArrayList<Map<String,Object>>();
   for(var t:baseline.path("loadedMetadata")){
    String sn=t.path("schema").asText(),tn=t.path("table").asText();var fields=t.path("fields");var bits=new ArrayList<ImmutableBitSet>();for(var k:t.path("keys")){var indices=new ArrayList<Integer>();for(var v:k)indices.add(v.asInt());bits.add(ImmutableBitSet.of(indices));}
    var table=new AbstractTable(){public RelDataType getRowType(RelDataTypeFactory factory){var b=factory.builder();for(var f:fields){if(!f.path("type").asText().startsWith("INTEGER"))throw new IllegalStateException("unexpected type");b.add(f.path("name").asText(),factory.createSqlType(SqlTypeName.INTEGER)).nullable(f.path("nullable").asBoolean());}return b.build();}public Statistic getStatistic(){return Statistics.of(null,bits,List.of(),List.of());}};
    var sub=schema.getSubSchema(sn);if(sub==null)sub=schema.add(sn,new AbstractSchema());sub.add(tn,table);
    var actual=table.getRowType(new org.apache.calcite.jdbc.JavaTypeFactoryImpl());boolean equal=true;for(int i=0;i<actual.getFieldCount();i++)equal &= actual.getFieldList().get(i).getName().equals(fields.get(i).path("name").asText())&&actual.getFieldList().get(i).getType().getFullTypeString().equals(fields.get(i).path("type").asText())&&actual.getFieldList().get(i).getType().isNullable()==fields.get(i).path("nullable").asBoolean();equal &= table.getStatistic().getKeys().equals(bits);var m=new LinkedHashMap<String,Object>();m.put("schema",sn);m.put("table",tn);m.put("equal",equal);m.put("rowType",actual.getFullTypeString());m.put("keys",bits.stream().map(ImmutableBitSet::asList).toList());parity.add(m);if(!equal)throw new IllegalStateException("metadata parity failed");
   }out.put("metadataParity",parity);
   var parser=SqlParser.config().withQuoting(Quoting.DOUBLE_QUOTE).withUnquotedCasing(Casing.TO_LOWER).withQuotedCasing(Casing.UNCHANGED).withCaseSensitive(true);
   phase="conversion";try(var planner=Frameworks.getPlanner(Frameworks.newConfigBuilder().parserConfig(parser).defaultSchema(schema).typeSystem(new RelDataTypeSystemImpl(){public int getMaxPrecision(SqlTypeName type){return type==SqlTypeName.TIMESTAMP?6:super.getMaxPrecision(type);}}).sqlToRelConverterConfig(SqlToRelConverter.config().withRelBuilderConfigTransform(c->c.withAggregateUnique(true).withSimplify(false))).build())){
    var validated=planner.validate(planner.parse(sql));RelNode rel=planner.rel(validated).project();String before=RelOptUtil.toString(rel);out.put("beforePlan",before);boolean same=before.equals(baseline.path("initialPlan").asText());out.put("initialPlanParity008",same);out.put("beforeMetadata",metadata(rel));if(!same)throw new IllegalStateException("conversion plan differs from008; do not interpret rule gap");
    var instructions=new HepProgramBuilder().addMatchOrder(HepMatchOrder.BOTTOM_UP).addMatchLimit(1000);var ruleConfigs=new ArrayList<Map<String,Object>>();
    for(var r:program.path("ordered_rules")){String name=r.asText();var rule=(RelOptRule)CoreRules.class.getField(name).get(null);instructions.addRuleInstance(rule);var x=new LinkedHashMap<String,Object>();x.put("selectedId",name);x.put("rule",rule.toString());x.put("class",rule.getClass().getName());if(rule instanceof RelRule<?> rr){var rb=rr.config.relBuilderFactory().create(rel.getCluster(),null);var field=RelBuilder.class.getDeclaredField("config");field.setAccessible(true);var b=(RelBuilder.Config)field.get(rb);x.put("builderAggregateUnique",b.aggregateUnique());x.put("builderSimplify",b.simplify());x.put("builderConfig",b.toString());}ruleConfigs.add(x);}
    out.put("ruleConfigs",ruleConfigs);out.put("selectedProgram",program);var events=new Events();var hep=new HepPlanner(instructions.build());hep.addListener(events);phase="hep";hep.setRoot(rel);RelNode result=hep.findBestExp();out.put("attemptEvents",events.attempts);out.put("productionEvents",events.productions);out.put("afterPlan",RelOptUtil.toString(result));out.put("afterMetadata",metadata(result));out.put("planTextChanged",!before.equals(RelOptUtil.toString(result)));out.put("status","completed");
   }
  }catch(Exception e){out.put("status","error");out.put("phase",phase);out.put("errorClass",e.getClass().getName());out.put("errorMessage",e.getMessage());out.put("stack",Arrays.stream(e.getStackTrace()).limit(12).map(Object::toString).toList());}
  System.out.println(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out));
 }
}

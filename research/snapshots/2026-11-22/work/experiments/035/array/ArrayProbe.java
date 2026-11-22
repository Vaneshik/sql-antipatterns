package io.github.vaneshik.sqlantipatterns;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.calcite.avatica.util.*;
import org.apache.calcite.sql.parser.SqlParser;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.rel.*;
import org.apache.calcite.rel.core.*;
import org.apache.calcite.rel.type.*;
import org.apache.calcite.rex.*;
import org.apache.calcite.tools.*;
import org.apache.calcite.sql2rel.SqlToRelConverter;
public class ArrayProbe {
 static Object length(RexNode n){
  if(n instanceof RexCall c && c.getKind()==org.apache.calcite.sql.SqlKind.ARRAY_VALUE_CONSTRUCTOR) return c.operands.size();
  return "UNKNOWN";
 }
 static void visit(RelNode n,List<Map<String,Object>> out){
  if(n instanceof Uncollect u){
   var x=new LinkedHashMap<String,Object>();x.put("actualJavaClass",n.getClass().getName());x.put("relationalInputCount",n.getInputs().size());x.put("withOrdinality",u.withOrdinality);
   x.put("arrayOperandCount",u.getInput().getRowType().getFieldCount());x.put("inputRowType",u.getInput().getRowType().getFullTypeString());x.put("outputRowType",u.getRowType().getFullTypeString());x.put("outputFieldNullability",u.getRowType().getFieldList().stream().map(f->Map.of("name",f.getName(),"nullable",f.getType().isNullable())).toList());
   var arrays=new ArrayList<Map<String,Object>>();var lengths=new ArrayList<Object>();
   for(var f:u.getInput().getRowType().getFieldList()){
    var a=new LinkedHashMap<String,Object>();a.put("name",f.getName());a.put("arrayType",f.getType().getFullTypeString());a.put("elementType",f.getType().getComponentType()==null?"UNKNOWN":f.getType().getComponentType().getFullTypeString());
    RexNode expr=u.getInput() instanceof Project pr?pr.getProjects().get(f.getIndex()):null;
    var component=f.getType().getComponentType();boolean scalarShape=component!=null && !component.isStruct() && component.getComponentType()==null && component.getSqlTypeName()!=SqlTypeName.MAP;a.put("shape",scalarShape?"ONE_DIMENSIONAL_SCALAR":"UNKNOWN");Object len=expr==null||!scalarShape?"UNKNOWN":length(expr);a.put("literalConstructorLength",len);a.put("rexClass",expr==null?"UNKNOWN":expr.getClass().getName());arrays.add(a);lengths.add(len);
   }
   x.put("arrays",arrays);boolean known=lengths.stream().allMatch(v->v instanceof Integer);boolean unequal=known&&lengths.stream().distinct().count()>1;
   x.put("lengthMismatch",known?unequal:"UNKNOWN");x.put("paddingRiskUnderPGContract",known?(unequal?"PRESENT":"ABSENT_FOR_THESE_LITERAL_LENGTHS"):"UNKNOWN");
   x.put("zipSemantics","SOURCE_PG_MULTIARG_UNNEST_CONTRACT; not inferred from a RelNode class name");
   x.put("diagnostic",!known?"Length/shape UNKNOWN; no inferred padding conclusion.":unequal?"Multi-array expansion has unequal literal lengths; PostgreSQL pads shorter arrays. Confirm padding is intended.":"No unequal-length advisory for this literal control.");x.put("businessIntent","UNKNOWN");x.put("russianExplanation",!known?"Длины или форма массивов неизвестны; вывод о padding не установлен.":unequal?"Два литеральных массива имеют длины 2 и 3. По контракту PostgreSQL multi-UNNEST получается 3 строки, в последней a дополнено SQL NULL. Фактический Calcite RelType здесь отмечает оба поля NOT NULL: это граница соответствия типов backend-контракту, а не доказательство неправильного выполнения Calcite. Намерение пользователя неизвестно.":"Два литеральных массива имеют равные длины 2 и 2; предупреждение о дополнении короткого массива не требуется. Это не проверка всех возможных NULL/shape случаев.");out.add(x);
  }for(var c:n.getInputs())visit(c,out);
 }
 public static void main(String[]args)throws Exception{
  var cfg=SqlParser.config().withQuoting(Quoting.DOUBLE_QUOTE).withUnquotedCasing(Casing.TO_LOWER).withQuotedCasing(Casing.UNCHANGED).withCaseSensitive(true);
  var outputs=new ArrayList<Object>();String[]sqls={"select * from unnest(ARRAY[1,2], ARRAY['foo','bar','baz']) as x(a,b)","select * from unnest(ARRAY[1,2], ARRAY['foo','bar']) as x(a,b)"};
  for(int i=0;i<sqls.length;i++)try(Planner planner=Frameworks.getPlanner(Frameworks.newConfigBuilder().parserConfig(cfg).defaultSchema(DemoSchema.create()).typeSystem(new RelDataTypeSystemImpl(){@Override public int getMaxPrecision(SqlTypeName t){return t==SqlTypeName.TIMESTAMP?6:super.getMaxPrecision(t);}}).sqlToRelConverterConfig(SqlToRelConverter.config().withRelBuilderConfigTransform(c->c.withAggregateUnique(true).withSimplify(false))).build())){
   var validated=planner.validate(planner.parse(sqls[i]));RelNode rel=planner.rel(validated).project();var found=new ArrayList<Map<String,Object>>();visit(rel,found);outputs.add(Map.of("id",i==0?"EXT31-ARRAY-ZIP-PADDING":"AUTHORED-EQUAL-LENGTH-CONTROL","origin",i==0?"externalPGdocumentation":"authoredControl","sql",sqls[i],"uncollectFacts",found,"java",System.getProperty("java.version"),"calcite",RelNode.class.getPackage().getImplementationVersion()));
  }
  System.out.println(new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(outputs));
 }
}

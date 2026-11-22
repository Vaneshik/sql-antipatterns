import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.vaneshik.sqlantipatterns.Analyzer;
import java.util.*;
import org.apache.calcite.rel.type.*;
import org.apache.calcite.schema.*;
import org.apache.calcite.schema.impl.*;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.tools.Frameworks;
import org.apache.calcite.util.ImmutableBitSet;

/** Isolated in-memory Calcite metadata fixture; no database connection. */
public class SchemaIdentityProbe {
    static AbstractTable table(boolean unique) {
        return new AbstractTable() {
            public RelDataType getRowType(RelDataTypeFactory factory) {
                return factory.builder().add("id", SqlTypeName.INTEGER).nullable(false).build();
            }
            public Statistic getStatistic() {
                return Statistics.of(null, unique ? List.of(ImmutableBitSet.of(0)) : List.of(), List.of(), List.of());
            }
        };
    }
    static SchemaPlus schema(String rightName, boolean leftUnique, boolean rightUnique) {
        SchemaPlus root = Frameworks.createRootSchema(true);
        root.add("a", new AbstractSchema()).add("t", table(leftUnique));
        root.add("b", new AbstractSchema()).add(rightName, table(rightUnique));
        return root;
    }
    public static void main(String[] args) throws Exception {
        var cases = new ArrayList<Map<String,Object>>();
        for (String rightName : List.of("t", "u")) {
            String sql = "SELECT DISTINCT l.id FROM a.t l LEFT JOIN b." + rightName + " r ON l.id = r.id";
            var result = new Analyzer().analyze(sql, schema(rightName, false, true));
            var record = new LinkedHashMap<String,Object>();
            record.put("case", rightName.equals("t") ? "same_basename" : "different_basename_control");
            record.put("input", sql);
            record.put("beforePlan", result.plan());
            record.put("beforeProperties", result.properties());
            record.put("rules", result.rules());
            record.put("changed", result.optimized().changed());
            record.put("output", result.optimized().sql());
            record.put("afterPlan", result.optimized().plan());
            cases.add(record);
        }
        System.out.println(new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(cases));
    }
}

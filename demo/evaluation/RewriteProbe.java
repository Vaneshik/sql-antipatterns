import io.github.vaneshik.sqlantipatterns.Analyzer;
import io.github.vaneshik.sqlantipatterns.PostgresSchema;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.util.*;
import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.rel.type.RelDataTypeFactory;
import org.apache.calcite.schema.impl.AbstractTable;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.tools.Frameworks;

public class RewriteProbe {
    private static Analyzer.Result analyze(String sql, boolean select4) throws Exception {
        if (!select4) {
            return new Analyzer().analyze(sql);
        }
        var schema = Frameworks.createRootSchema(true);
        class Select4Table extends AbstractTable implements PostgresSchema.StableScan {
            @Override
            public RelDataType getRowType(RelDataTypeFactory factory) {
                return factory.builder()
                        .add("n", SqlTypeName.INTEGER).nullable(true)
                        .add("log", SqlTypeName.INTEGER).nullable(true).build();
            }
        }
        schema.add("t1", new Select4Table());
        return new Analyzer().analyze(sql, schema);
    }

    public static void main(String[] args) throws Exception {
        ObjectMapper json = new ObjectMapper();
        var cases = json.readTree(Files.readString(Path.of(args[0])));
        var results = new ArrayList<Object>();
        for (var item : cases) {
            var result = new LinkedHashMap<String, Object>();
            result.put("id", item.get("id").asText());
            try {
                boolean select4 = item.path("schema").asText().equals("select4");
                var before = analyze(item.get("sql").asText(), select4);
                var after = before.optimized();
                result.put("sql", after.sql());
                result.put("changed", after.changed());
                result.put("plan", after.plan());
                result.put("beforePlan", before.plan());
                var rebuilt = analyze(after.sql(), select4);
                result.put("stable", !rebuilt.optimized().changed() && rebuilt.plan().equals(after.plan()));
            } catch (Exception e) {
                result.put("error", e.toString());
            }
            results.add(result);
        }
        System.out.println(json.writeValueAsString(results));
    }
}

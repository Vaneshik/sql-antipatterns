package io.github.vaneshik.sqlantipatterns;

import com.fasterxml.jackson.core.type.TypeReference;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.calcite.sql.parser.SqlParseException;
import org.apache.calcite.sql.parser.SqlParser;
import org.apache.calcite.sql.parser.SqlParserPos;

/** Schema-free inspection. These observations never authorize an SQL rewrite. */
public final class DialectAnalysis {
    public record Report(String dialect, List<String> keywords, List<String> findings, String error) {}

    public static List<String> dialects() {
        return PropertyAnalysis.runWorker(Map.of("action", "dialects"), new TypeReference<>() {});
    }

    public static Report inspect(String sql, String dialect) {
        return PropertyAnalysis.runWorker(Map.of("action", "inspect", "sql", sql, "dialect", dialect),
                new TypeReference<>() {});
    }

    record PlanInput(String sql, boolean planOnly, String unsupportedOperator, boolean withTies, boolean parameters) {}

    private static final List<String> RESERVED = reservedWords();

    private static List<String> reservedWords() {
        var grammar = SqlParser.create("", Analyzer.PARSER).getMetadata();
        return grammar.getTokens().stream().filter(grammar::isReservedWord)
                .map(token -> token.toLowerCase(Locale.ROOT)).toList();
    }

    static PlanInput forCalcite(String sql) throws SqlParseException {
        PlanInput input = PropertyAnalysis.runWorker(Map.of("action", "for-calcite", "sql", sql, "reserved", RESERVED),
                new TypeReference<>() {});
        if (input.unsupportedOperator() != null) {
            throw new SqlParseException("PostgreSQL читает «" + input.unsupportedOperator()
                    + "» как один оператор. Если нужен отдельный знак числа, поставьте перед ним пробел.",
                    SqlParserPos.ZERO, new int[0][], new String[0], null);
        }
        return input;
    }
}

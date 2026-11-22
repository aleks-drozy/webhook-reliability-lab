package lab.check;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Keeps RULES.md in step with the rule list in the code. */
class RulesDocTest {

    private static final Pattern MARK =
            Pattern.compile("provider advice|lab design choice|not applicable for this provider");

    private static String rulesMd() throws IOException {
        return Files.readString(Path.of("RULES.md"), StandardCharsets.UTF_8);
    }

    @Test
    void everyRuleIdAndDocUrlIsInRulesMd() throws IOException {
        List<String> ids = Rules.all().stream().map(Rules.Rule::id).toList();
        assertEquals("R1 R2 R3 R4 R5 R6 R7 R8 R9 R10 R11 R12 R13 ID1 ID2 ID3 ID4 ID5 ID6 ID7", String.join(" ", ids));
        String doc = rulesMd();
        List<String> missing = new ArrayList<>();
        for (Rules.Rule rule : Rules.all()) {
            if (!doc.contains("| " + rule.id() + " |")) {
                missing.add(rule.id());
            }
            if (!doc.contains(rule.docUrl())) {
                missing.add(rule.docUrl());
            }
        }
        assertEquals(List.of(), missing);
    }

    /**
     * One mark per provider cell: each of the rows for R4, R5, R6 and R13 holds exactly 3 marks, one for each
     * provider. Only those four table rows are counted, not the legend above them (review of 2026-11-22).
     */
    @Test
    void eachProviderRowHoldsExactlyThreeMarks() throws IOException {
        List<String> rows = rulesMd().lines().filter(line -> line.matches("[|] (R4|R5|R6|R13), .*")).toList();
        assertEquals(4, rows.size(), rows.toString());
        rows.forEach(row -> assertEquals(3, MARK.matcher(row).results().count(), row));
    }
}

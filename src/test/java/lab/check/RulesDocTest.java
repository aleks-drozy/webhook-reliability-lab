package lab.check;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    /** At least one mark per provider cell: 4 rules (R4, R5, R6, R13) by 3 providers. */
    @Test
    void theThreeMarksAppearAtLeastTwelveTimes() throws IOException {
        long count = MARK.matcher(rulesMd()).results().count();
        assertTrue(count >= 12, "the marks appear " + count + " times, at least 12 are needed");
    }
}

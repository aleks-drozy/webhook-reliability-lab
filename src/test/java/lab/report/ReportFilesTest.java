package lab.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import lab.check.ReceiverFactory;
import lab.check.Rules;
import lab.planted.Planted;
import lab.receiver.ReferenceReceiver;

/** The two files the reports write, each written into a temporary folder so nothing lands in the repo. */
class ReportFilesTest {

    /**
     * With the registered planted receivers every receiver rule names at least one item its checks caught. No
     * planted store was written (DECISIONS.md F2), so the idempotency rules say teeth not measured.
     */
    @Test
    void traceWritesOneLinePerRuleWithThePlantedItemsItsChecksCaught(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("evidence/traceability.csv");
        Traceability.write(file);
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        assertEquals("rule,doc_url,checks,planted_caught", lines.get(0));
        assertEquals(Rules.all().size() + 1, lines.size());
        for (int i = 0; i < Rules.all().size(); i++) {
            Rules.Rule rule = Rules.all().get(i);
            assertTrue(lines.get(i + 1).startsWith(rule.id() + "," + rule.docUrl() + ","), lines.get(i + 1));
            boolean idempotency = rule.id().startsWith("ID");
            assertEquals(idempotency, lines.get(i + 1).endsWith(",teeth not measured"), lines.get(i + 1));
        }
        assertEquals("R11," + Rules.byId("R11").docUrl() + ",R11,P12-unknown-type-gets-4xx", lines.get(11));
        assertEquals("ID5," + Rules.byId("ID5").docUrl() + ",ID5,teeth not measured", lines.get(18));
    }

    /** A receiver that never drains is caught by checks under some rules, and those rules name it. */
    @Test
    void aRuleWhoseChecksCaughtAPlantedItemNamesIt() {
        ReceiverFactory neverDrains = config -> new ReferenceReceiver(config) {
            @Override
            public void drain() {
            }
        };
        List<String> lines = Traceability.table(List.of(new Planted("p1", "stub", "same-folder", neverDrains)))
                .lines().toList();
        assertTrue(lines.get(7).startsWith("R7,") && lines.get(7).endsWith(",p1"), lines.get(7));
        assertTrue(lines.get(14).startsWith("ID1,") && lines.get(14).endsWith(",teeth not measured"), lines.get(14));
    }

    @Test
    void theReportPageIsOneUtf8FileWithACharsetTagAndEscapedText(@TempDir Path dir) throws IOException {
        Path page = dir.resolve("report/index.html");
        HtmlReport.write(page, "a < b & c > d\n");
        String html = Files.readString(page, StandardCharsets.UTF_8);
        assertTrue(html.startsWith("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n"), html);
        assertTrue(html.contains("<pre>\na &lt; b &amp; c &gt; d\n</pre>"), html);
    }
}

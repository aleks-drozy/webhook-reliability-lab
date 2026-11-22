package lab.report;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.LongStream;
import lab.planted.PlantedCatalogue;

/**
 * The report page: one static file, written as UTF-8 with a charset meta tag. It holds the console report in one
 * pre block. The separate tables of spec section 10 were the second item of the cut order (DECISIONS.md F2).
 */
public final class HtmlReport {

    public static final String PATH = "report/index.html";

    private HtmlReport() {
    }

    /** The report command: runs the demo's report with its default seeds and the config's scheme. */
    public static void write(Path file) {
        List<Long> seeds = LongStream.range(0, ConsoleReport.DEFAULT_SEED_COUNT).boxed().toList();
        write(file, ConsoleReport.run(seeds, ConsoleReport.config().scheme(), PlantedCatalogue.correctReceivers(),
                PlantedCatalogue.receivers(), PlantedCatalogue.careless()).text());
    }

    public static void write(Path file, String report) {
        String escaped = report.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        save(file, "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n"
                + "<title>Webhook Reliability Lab report</title>\n</head>\n<body>\n<pre>\n" + escaped
                + "</pre>\n</body>\n</html>\n");
    }

    /** Writes the text through Java as UTF-8, creating the folders first. */
    static void save(Path file, String text) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

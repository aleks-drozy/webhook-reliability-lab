package lab.planted;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * What planted/REGISTER.csv and planted/PREDICTIONS.csv hold: the registered ids, the hand-written reasons that
 * make an item EQUIVALENT, and the predictions. Both files are read as UTF-8 and no field holds a comma (P17).
 */
public record Register(List<String> ids, Map<String, String> equivalentReasons, Map<String, String> predictions) {

    public static final String REGISTER_FILE = "planted/REGISTER.csv";
    public static final String PREDICTIONS_FILE = "planted/PREDICTIONS.csv";

    public static Register load() {
        return load(Path.of(REGISTER_FILE), Path.of(PREDICTIONS_FILE));
    }

    public static Register load(Path registerFile, Path predictionsFile) {
        List<String[]> registered = rows(registerFile, "id,description,authoring,equivalent_reason");
        Map<String, String> reasons = registered.stream().filter(row -> !row[3].isBlank())
                .collect(Collectors.toMap(row -> row[0], row -> row[3]));
        Map<String, String> predictions = rows(predictionsFile, "id,predicted,predicted_checks").stream()
                .collect(Collectors.toMap(row -> row[0], row -> (row[1] + " " + row[2]).strip()));
        return new Register(registered.stream().map(row -> row[0]).toList(), reasons, predictions);
    }

    /** The rows under the header. A wrong header or a row with another number of cells is an IllegalStateException. */
    private static List<String[]> rows(Path file, String header) {
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        int width = header.split(",").length;
        List<String[]> rows = lines.stream().skip(1).filter(line -> !line.isBlank()).map(line -> line.split(",", -1))
                .toList();
        if (lines.isEmpty() || !lines.get(0).equals(header) || rows.stream().anyMatch(row -> row.length != width)) {
            throw new IllegalStateException(file.getFileName() + " must start with " + header + " and keep its width");
        }
        return rows;
    }
}

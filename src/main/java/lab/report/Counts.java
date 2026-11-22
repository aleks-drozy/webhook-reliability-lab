package lab.report;

import java.nio.file.Path;
import java.util.Locale;

/** The numbers block printed by the counts command. Every figure is computed when it is called. */
public final class Counts {

    private Counts() {
    }

    /** The block for the repo in the current directory. The demo scripts change to the repo root first. */
    public static String block() {
        return block(Path.of(""));
    }

    /** The block for the repo at the given root. Lines end with a line feed on every operating system. */
    public static String block(Path repoRoot) {
        LineCounter.Totals t = LineCounter.count(repoRoot);
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT,
                "Java lines (non-blank, non-comment, src/main plus src/test): %d in %d files (cap %d)",
                t.codeLines(), t.files(), LineCounter.MAX_TOTAL_LINES));
        sb.append('\n');
        sb.append(String.format(Locale.ROOT, "Longest line: %d characters at %s (limit %d)",
                t.longestLine(), t.longestLineAt(), LineCounter.MAX_LINE_LENGTH));
        sb.append('\n');
        sb.append(String.format(Locale.ROOT, "Largest class: %d lines in %s (limit %d)",
                t.largestClass(), t.largestClassFile(), LineCounter.MAX_CLASS_LINES));
        sb.append('\n');
        return sb.toString();
    }
}

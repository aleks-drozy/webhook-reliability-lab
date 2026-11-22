package lab.sender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import lab.check.ReferenceModel;
import lab.event.Event;
import lab.event.EventCodec;
import lab.sig.Schemes;
import lab.sig.SignatureScheme;
import lab.sig.Verdict;

class FaultScheduleTest {

    private static final Secrets SECRETS = Secrets.load(Path.of(Secrets.EXAMPLE_FILE)).secrets();
    private static final int SEEDS = 300;

    @Test
    void thereAreFourteenKindsAndADuplicateIsAcknowledgedWhileAStaleReplayIsRejected() {
        List<FaultKind> kinds = List.of(FaultKind.values());
        assertEquals(14, kinds.size());
        assertEquals(14, kinds.stream().map(FaultKind::label).distinct().count());
        assertEquals(8, kinds.stream().filter(FaultKind::expectAccept).count());
        assertEquals("2xx",FaultKind.DUPLICATE_INSIDE_TOLERANCE.expectedClass());
        assertEquals("4xx", FaultKind.STALE_REPLAY.expectedClass());
    }

    /**
     * Every kind is in every schedule, expectAccept is the kind's class, the clock only moves forward, and the
     * scheme's own verify agrees with expectAccept at both ends of the tolerance range the schedule supports.
     */
    @Test
    void everyScheduleHoldsEveryKindAndTheSchemeAgreesWithEachExpectedClass() {
        for (SignatureScheme scheme : Schemes.all()) {
            String headerKey = scheme.headerName().toLowerCase(Locale.ROOT);
            for (long seed = 0; seed < SEEDS; seed++) {
                Set<FaultKind> kinds = EnumSet.noneOf(FaultKind.class);
                long last = FaultSchedule.START;
                for (Planned p : FaultSchedule.build(seed, scheme, SECRETS)) {
                    String label = scheme.name() + " seed " + seed + " " + p.kind() + " sent at " + p.sendAt();
                    kinds.add(p.kind());
                    assertEquals(p.kind().expectAccept(), p.expectAccept(), label);
                    assertTrue(p.sendAt() > last, label);
                    last = p.sendAt();
                    for (long tolerance : List.of(FaultSchedule.MAX_AGE_ACCEPTED, FaultSchedule.MIN_SKEW_REJECTED)) {
                        Verdict verdict = scheme.verify(p.delivery().body(), p.delivery().headers().get(headerKey),
                                List.of(SECRETS.current()), p.sendAt(), tolerance);
                        assertEquals(p.expectAccept(), verdict == Verdict.VALID, label + ": " + verdict);
                    }
                }
                assertEquals(EnumSet.allOf(FaultKind.class), kinds, scheme.name() + " seed " + seed);
            }
        }
    }

    /**
     * Plan point P19: applied by mistake, a delivery that must be rejected would change the expected state. An
     * accepted one would not, because it is a timeline event, a duplicate or a twin. A twin has a new id and the
     * same type, order, note and created value as a timeline event. A real repeat is a timeline note.
     */
    @Test
    void onlyADeliveryThatMustBeRejectedWouldChangeTheExpectedState() {
        for (long seed = 0; seed < SEEDS; seed++) {
            List<Event> timeline = FaultSchedule.timeline(seed);
            String expected = ReferenceModel.expected(timeline).digest();
            for (Planned p : FaultSchedule.build(seed, Schemes.byName("timestamped-hex"), SECRETS)) {
                Event event = EventCodec.decode(p.delivery().body());
                String label = "seed " + seed + " " + p.kind() + " " + event;
                List<Event> withIt = new ArrayList<>(timeline);
                withIt.add(event);
                assertEquals(!p.expectAccept(), !expected.equals(ReferenceModel.expected(withIt).digest()), label);
                boolean twin = timeline.stream().anyMatch(e -> !e.id().equals(event.id())
                        && new Event(event.id(), e.type(), e.objectId(), e.noteId(), e.created()).equals(event));
                assertEquals(p.kind() == FaultKind.TWIN, twin, label);
                if (p.kind() == FaultKind.REAL_REPEAT) {
                    assertTrue(timeline.contains(event) && Event.ORDER_NOTE_ADDED.equals(event.type()), label);
                }
            }
        }
    }

    @Test
    void theConfigLoaderNamesAMissingKey(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("config.properties");
        Files.writeString(file, "secret.current=a\nsecret.previous=b\ntolerance.seconds=300\nscheme=timestamped-hex\n",
                StandardCharsets.UTF_8);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> Secrets.load(file));
        assertEquals("the config has no value for secret.wrong", e.getMessage());
        assertEquals(3, Set.of(SECRETS.current(), SECRETS.previous(), SECRETS.wrong()).size());
    }
}

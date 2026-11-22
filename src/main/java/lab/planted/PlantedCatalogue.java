package lab.planted;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import lab.receiver.ReferenceReceiver;

/**
 * Everything the scoreboard scores. The planted receivers were written after the freeze by a separate agent in a
 * copy of the repo without the checks, the tests and the vectors (DECISIONS.md T1). Their rows in
 * planted/REGISTER.csv carry the full description of each fault.
 */
public final class PlantedCatalogue {

    private PlantedCatalogue() {
    }

    /** One receiver per fault: P01 to P06 in the signature step, P07 to P13 after it. */
    public static List<Planted> receivers() {
        return Stream.concat(SignatureFaults.receivers().stream(), HandlingFaults.receivers().stream()).toList();
    }

    /** Stays empty: planted idempotency stores were the first item of the cut order (DECISIONS.md F2). */
    public static List<PlantedStore> stores() {
        return List.of();
    }

    /** The planted receiver the demo shows beside the reference receiver: the one that skips the signature check. */
    public static Optional<Planted> careless() {
        return receivers().stream().filter(item -> item.id().equals("P01-no-signature-check")).findFirst();
    }

    /**
     * The correct receivers. The scoreboard scores them with the same call, so any FAIL is a false alarm. There is
     * one: the alternate receiver was the last item of the cut order (DECISIONS.md Z2).
     */
    public static List<Planted> correctReceivers() {
        return List.of(new Planted("reference", "correct receiver", "control", ReferenceReceiver::new));
    }
}

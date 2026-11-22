package lab.planted;

import java.util.List;
import java.util.Optional;
import lab.receiver.AlternateReceiver;
import lab.receiver.ReferenceReceiver;

/**
 * Everything the scoreboard scores. The planted lists are empty until the planted receivers are written after
 * the freeze and registered (plan points P16 and P17).
 */
public final class PlantedCatalogue {

    private PlantedCatalogue() {
    }

    public static List<Planted> receivers() {
        return List.of();
    }

    /** Stays empty: planted idempotency stores were the first item of the cut order (DECISIONS.md F2). */
    public static List<PlantedStore> stores() {
        return List.of();
    }

    /** The planted receiver the demo shows beside the reference receiver. Empty while none is registered. */
    public static Optional<Planted> careless() {
        return Optional.empty();
    }

    /** The two correct receivers. The scoreboard scores them with the same call, so any FAIL is a false alarm. */
    public static List<Planted> correctReceivers() {
        return List.of(new Planted("reference", "correct receiver", "control", ReferenceReceiver::new),
                new Planted("alternate", "correct receiver", "control", AlternateReceiver::new));
    }
}

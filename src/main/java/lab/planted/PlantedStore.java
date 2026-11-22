package lab.planted;

import java.util.function.Supplier;
import lab.idem.Idempotency;

/** An idempotency store broken on purpose. None are written: the cut order removed them (DECISIONS.md F2). */
public record PlantedStore(String id, String description, String authoring, Supplier<Idempotency> factory) {
}

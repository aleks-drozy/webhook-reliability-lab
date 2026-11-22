package lab.sender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import lab.receiver.Delivery;
import lab.sig.Schemes;
import lab.sig.SignatureScheme;

class DeterminismTest {

    private static final Secrets SECRETS = Secrets.load(Path.of(Secrets.EXAMPLE_FILE)).secrets();

    @Test
    void oneSeedGivesTheSameHashTwiceAndDifferentSeedsGiveDifferentHashes() {
        for (SignatureScheme scheme : Schemes.all()) {
            String first = FaultSchedule.sha256(FaultSchedule.build(42L, scheme, SECRETS));
            assertEquals(first, FaultSchedule.sha256(FaultSchedule.build(42L, scheme, SECRETS)), scheme.name());
            assertNotEquals(first, FaultSchedule.sha256(FaultSchedule.build(43L, scheme, SECRETS)), scheme.name());
            Set<String> hashes = new HashSet<>();
            for (long seed = 0; seed < 100; seed++) {
                hashes.add(FaultSchedule.sha256(FaultSchedule.build(seed, scheme, SECRETS)));
            }
            assertEquals(100, hashes.size(), scheme.name() + ": two of 100 seeds gave the same schedule");
        }
    }

    /** Changing any one of the five parts of one delivery changes the hash. The order of header keys does not. */
    @Test
    void theHashCoversBodyHeadersKindExpectAcceptAndSendAt() {
        List<Planned> schedule = FaultSchedule.build(7L, Schemes.byName("timestamped-hex"), SECRETS);
        String hash = FaultSchedule.sha256(schedule);
        Planned p = schedule.stream().filter(planned -> !planned.delivery().headers().isEmpty()).findFirst().get();
        int at = schedule.indexOf(p);
        byte[] body = p.delivery().body().clone();
        body[body.length - 2]++;
        Map<String, String> headers = new LinkedHashMap<>(p.delivery().headers());
        headers.put("x-extra", "1");
        FaultKind otherKind = p.kind() == FaultKind.TWIN ? FaultKind.V0_ONLY : FaultKind.TWIN;
        List<Planned> changes = List.of(
                new Planned(new Delivery(body, p.delivery().headers()), p.kind(), p.expectAccept(), p.sendAt()),
                new Planned(new Delivery(p.delivery().body(), headers), p.kind(), p.expectAccept(), p.sendAt()),
                new Planned(p.delivery(), otherKind, p.expectAccept(), p.sendAt()),
                new Planned(p.delivery(), p.kind(), !p.expectAccept(), p.sendAt()),
                new Planned(p.delivery(), p.kind(), p.expectAccept(), p.sendAt() + 1));
        List<Planned> copy = new ArrayList<>(schedule);
        for (Planned changed : changes) {
            copy.set(at, changed);
            assertNotEquals(hash, FaultSchedule.sha256(copy), changed.toString());
        }
        Map<String, String> otherOrder = new LinkedHashMap<>(Map.of("x-extra", "1"));
        otherOrder.putAll(p.delivery().headers());
        Planned sameHeadersInOtherOrder =
                new Planned(new Delivery(p.delivery().body(), otherOrder), p.kind(), p.expectAccept(), p.sendAt());
        assertEquals(FaultSchedule.sha256(List.of(changes.get(1))),
                FaultSchedule.sha256(List.of(sameHeadersInOtherOrder)));
    }
}

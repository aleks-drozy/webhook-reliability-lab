package lab.check;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import lab.receiver.AlternateReceiver;
import lab.receiver.ReferenceReceiver;

/** The catalogue as a whole: one check per receiver rule, and no false alarm for either correct receiver. */
class ReceiverRulesTest {

    private static final Map<String, ReceiverFactory> CORRECT =
            Map.of("reference", ReferenceReceiver::new, "alternate", AlternateReceiver::new);

    @Test
    void theCatalogueHasExactlyOneCheckForEachOfR1ToR13ThenTheInvariantsAndTheVectors() {
        List<Check> checks = CheckCatalogue.receiverChecks();
        String ids = String.join(" ", checks.stream().map(Check::id).toList());
        assertEquals("R1 R2 R3 R4 R5 R6 R7 R8 R9 R10 R11 R12 R13 I1 I2 I3 I4 I5 I6 VEC-HEX VEC-B64", ids);
        for (Check check : checks.subList(0, 13)) {
            assertEquals(check.id(), check.rule());
        }
        for (Check check : checks) {
            // Every rule field names a rule in RULES.md: byId throws for any other text.
            assertEquals(check.rule(), Rules.byId(check.rule()).id());
        }
        List<String> idemIds = CheckCatalogue.idempotencyChecks().stream().map(IdemCheck::id).toList();
        assertEquals(List.of("ID1", "ID2", "ID3", "ID4", "ID5", "ID6", "ID7"), idemIds);
    }

    @Test
    void everyCatalogueCheckPassesForBothCorrectReceivers() {
        List<String> notPassing = new ArrayList<>();
        for (Check check : CheckCatalogue.receiverChecks()) {
            for (Map.Entry<String, ReceiverFactory> receiver : CORRECT.entrySet()) {
                CheckResult result = Checks.run(check, receiver.getValue());
                if (result.status() != Status.PASS) {
                    notPassing.add(receiver.getKey() + " " + check.id() + ": " + result);
                }
            }
        }
        assertEquals(List.of(), notPassing);
    }
}

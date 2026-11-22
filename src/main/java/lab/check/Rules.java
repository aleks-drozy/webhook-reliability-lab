package lab.check;

import java.util.List;

/**
 * Every rule the lab checks, in one sentence each, with the doc page it was built against. RULES.md holds the
 * paraphrase of each page, the date read and the per-provider marks. RulesDocTest keeps the two in step.
 */
public final class Rules {

    /** One rule: its id (R1 to R13, ID1 to ID7), the rule in one sentence, and its doc page. */
    public record Rule(String id, String text, String docUrl) {
    }

    private static final String WEBHOOKS = "https://docs.stripe.com/webhooks";
    private static final String MESSAGES = "https://docs.whippy.ai/docs/introduction";
    private static final String KEYS = "https://docs.stripe.com/api/idempotent_requests";

    private static final List<Rule> ALL = List.of(
        new Rule("R1", "Verify the signature on the raw request bytes before parsing anything.", WEBHOOKS),
        new Rule("R2", "Reject a timestamp outside the tolerance, older or newer.", WEBHOOKS),
        new Rule("R3", "Accept if any v1 entry matches an accepted secret; ignore v0 and unknown entries.", WEBHOOKS),
        new Rule("R4", "A delivery with an event id already seen is acknowledged and changes nothing.", WEBHOOKS),
        new Rule("R5", "A twin event (new id, same type, object and content) changes nothing.", WEBHOOKS),
        new Rule("R6", "Several real events of a repeatable type for one object are all applied.", MESSAGES),
        new Rule("R7", "The final state is the same for every arrival order.", WEBHOOKS),
        new Rule("R8", "Fulfilment happens once per paid order and not at all for an unpaid one.", WEBHOOKS),
        new Rule("R9", "A rejected delivery changes no state.", WEBHOOKS),
        new Rule("R10", "Acknowledge first, then process: accept records the event, drain does the work.", WEBHOOKS),
        new Rule("R11", "A validly signed event of an unknown type is acknowledged and ignored.", WEBHOOKS),
        new Rule("R12", "A missing or malformed signature header is rejected.", WEBHOOKS),
        new Rule("R13", "created is not an ordering key and not a de-duplication key on its own.", WEBHOOKS),
        new Rule("ID1", "The first call with a key runs the operation and saves the result.", KEYS),
        new Rule("ID2", "The same key with the same request replays the saved response.", KEYS),
        new Rule("ID3", "A saved 500 is replayed.", KEYS),
        new Rule("ID4", "The same key with a different request is an error, and the operation does not run.", KEYS),
        new Rule("ID5", "A second call while the first is still running gets a conflict; it runs once.", KEYS),
        new Rule("ID6", "A request that fails validation is not saved; a later call with the key runs.", KEYS),
        new Rule("ID7", "A key expires 24 hours after it was saved, on the injected clock.", KEYS));

    private Rules() {
    }

    /** R1 to R13, then ID1 to ID7. */
    public static List<Rule> all() {
        return ALL;
    }

    /** The rule with this id. Throws IllegalArgumentException for an id that is not in the list. */
    public static Rule byId(String id) {
        return ALL.stream().filter(rule -> rule.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("unknown rule: " + id));
    }
}

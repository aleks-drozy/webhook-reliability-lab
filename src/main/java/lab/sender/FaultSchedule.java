package lab.sender;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import lab.event.Event;
import lab.event.EventCodec;
import lab.event.Timeline;
import lab.receiver.Delivery;
import lab.sig.Hmac;
import lab.sig.SignatureScheme;

/**
 * Builds the seeded list of deliveries for one lab run. new Random(seed) is the only source of variation, so
 * the same seed gives the same bytes.
 *
 * <p>There are two to four orders. Order 0 is paid, order 1 is not, and the others are either. Every event of
 * every timeline is delivered once, some of them re-spaced, signed with two secrets or given unknown header
 * entries. Twins and one or two deliveries of each kind that must be rejected are added, the arrival order is
 * shuffled, and then one or two duplicates go in just after their originals. A delivery that must be rejected
 * carries an event that would change the state if it were applied (plan point P19), with one exception: the
 * last delivery re-sends one accepted first delivery, the very same request, after the clock has moved on by
 * more than MIN_SKEW_REJECTED. That is a stale replay in the strict sense, and a receiver that answers a seen
 * event id before it checks the timestamp gets it wrong (review of 2026-11-22, DECISIONS.md W2).
 */
public final class FaultSchedule {

    /** A made-up start time for the clock, in epoch seconds. */
    public static final long START = 1_800_000_000L;
    /** A delivery that must be accepted is at most this many seconds old when it is sent, a duplicate included. */
    public static final long MAX_AGE_ACCEPTED = 120;
    /** A stale or future timestamp is more than this many seconds away from the clock. */
    public static final long MIN_SKEW_REJECTED = 86_400;

    /** The most seconds between two deliveries, and the most seconds a delivery is signed before it is sent. */
    private static final int MAX_STEP = 30;
    private static final String UNPAID_ORDER = "ord_1";
    /** Order 0's six events always get these, so every kind is in every schedule. VALID_FIRST means plain. */
    private static final List<FaultKind> ORDER_ZERO_FORMS = List.of(FaultKind.VALID_FIRST, FaultKind.RESPACED_BODY,
            FaultKind.ROLLED_SECRET, FaultKind.REAL_REPEAT, FaultKind.UNKNOWN_ENTRIES, FaultKind.VALID_FIRST);
    /** The other orders' events get one of these at random. */
    private static final List<FaultKind> FORMS = List.of(FaultKind.VALID_FIRST, FaultKind.VALID_FIRST,
            FaultKind.RESPACED_BODY, FaultKind.ROLLED_SECRET, FaultKind.UNKNOWN_ENTRIES);
    private static final List<String> BAD_TYPES =
            List.of(Event.ORDER_PAID, Event.ORDER_SHIPPED, Event.ORDER_DELIVERED, Event.ORDER_NOTE_ADDED);

    /** One delivery before it is timed and signed. step is the place in its order's timeline, or -1. */
    private record Draft(FaultKind kind, Event event, int step, Draft original) {
    }

    private final Random random;
    private final SignatureScheme scheme;
    private final Secrets secrets;

    private FaultSchedule(Random random, SignatureScheme scheme, Secrets secrets) {
        this.random = random;
        this.scheme = scheme;
        this.secrets = secrets;
    }

    public static List<Planned> build(long seed, SignatureScheme scheme, Secrets secrets) {
        return new FaultSchedule(new Random(seed), scheme, secrets).plan();
    }

    /** Every event of every order's timeline for this seed: the events a correct receiver ends up applying. */
    public static List<Event> timeline(long seed) {
        return orders(new Random(seed)).stream().flatMap(List::stream).toList();
    }

    /** The timeline of each order. This is the first use of the random numbers in build too, so the two agree. */
    private static List<List<Event>> orders(Random random) {
        int count = 2 + random.nextInt(3);
        List<List<Event>> orders = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            orders.add(Timeline.forOrder("ord_" + i, i == 0 || (i > 1 && random.nextBoolean())));
        }
        return orders;
    }

    private List<Planned> plan() {
        List<List<Event>> orders = orders(random);
        List<Event> timeline = orders.stream().flatMap(List::stream).toList();
        List<Draft> firsts = firstDeliveries(orders);
        List<Draft> drafts = new ArrayList<>(firsts);
        for (int n = 1 + random.nextInt(2); n > 0; n--) {
            Event e = timeline.get(random.nextInt(timeline.size()));
            Event twin = new Event(e.id() + "_twin" + n, e.type(), e.objectId(), e.noteId(), e.created());
            drafts.add(new Draft(FaultKind.TWIN, twin, -1, null));
        }
        for (FaultKind kind : FaultKind.values()) {
            for (int n = kind.expectAccept() ? 0 : 1 + random.nextInt(2); n > 0; n--) {
                drafts.add(new Draft(kind, badEvent(timeline, drafts.size()), -1, null));
            }
        }
        Collections.shuffle(drafts, random);
        // Order 0's created event arrives after its delivered event, so every schedule has one out of order.
        int created = drafts.indexOf(firsts.get(0));
        int delivered = drafts.indexOf(firsts.get(ORDER_ZERO_FORMS.size() - 1));
        if (created < delivered) {
            Collections.swap(drafts, created, delivered);
        }
        // At most two duplicates, each one or two places after its original, keeps them inside MAX_AGE_ACCEPTED.
        for (int n = 1 + random.nextInt(2); n > 0; n--) {
            Draft original = firsts.get(random.nextInt(firsts.size()));
            int at = Math.min(drafts.indexOf(original) + 1 + random.nextInt(2), drafts.size());
            drafts.add(at, new Draft(FaultKind.DUPLICATE_INSIDE_TOLERANCE, original.event(), -1, original));
        }
        Draft replayed = firsts.get(random.nextInt(firsts.size()));
        drafts.add(new Draft(FaultKind.STALE_REPLAY, replayed.event(), -1, replayed));
        return timeAndSign(drafts);
    }

    /**
     * One draft per timeline event. The two notes of a timeline are next to each other, so a note that follows a
     * note is the second one: the real repeat.
     */
    private List<Draft> firstDeliveries(List<List<Event>> orders) {
        List<Draft> drafts = new ArrayList<>();
        for (int i = 0; i < orders.size(); i++) {
            List<Event> events = orders.get(i);
            for (int step = 0; step < events.size(); step++) {
                Event e = events.get(step);
                boolean secondNote = step > 0 && Event.ORDER_NOTE_ADDED.equals(e.type())
                        && Event.ORDER_NOTE_ADDED.equals(events.get(step - 1).type());
                FaultKind form = i == 0 ? ORDER_ZERO_FORMS.get(step) : FORMS.get(random.nextInt(FORMS.size()));
                drafts.add(new Draft(secondNote ? FaultKind.REAL_REPEAT : form, e, step, null));
            }
        }
        return drafts;
    }

    /** A payment, shipment or delivery for the unpaid order, or a note that is in no timeline. */
    private Event badEvent(List<Event> timeline, int n) {
        String type = BAD_TYPES.get(random.nextInt(BAD_TYPES.size()));
        if (type.equals(Event.ORDER_NOTE_ADDED)) {
            String order = timeline.get(random.nextInt(timeline.size())).objectId();
            return new Event("evt_bad_" + n, type, order, "note_bad_" + n, START + n);
        }
        return new Event("evt_bad_" + n, type, UNPAID_ORDER, null, START + n);
    }

    /**
     * Gives each draft its send time and its delivery, in arrival order. A plain first delivery is OUT_OF_ORDER
     * when a later event of its own timeline has already arrived, and VALID_FIRST otherwise.
     */
    private List<Planned> timeAndSign(List<Draft> drafts) {
        List<Planned> planned = new ArrayList<>();
        Map<String, Integer> latestStep = new HashMap<>();
        long sendAt = START;
        for (Draft draft : drafts) {
            // A replay of an earlier request is sent after the clock has jumped past every tolerance the run allows.
            boolean replay = draft.original() != null && draft.kind() == FaultKind.STALE_REPLAY;
            sendAt += 1 + random.nextInt(MAX_STEP) + (replay ? MIN_SKEW_REJECTED : 0);
            FaultKind kind = draft.kind();
            if (draft.step() >= 0) {
                int latest = latestStep.getOrDefault(draft.event().objectId(), -1);
                kind = kind == FaultKind.VALID_FIRST && latest > draft.step() ? FaultKind.OUT_OF_ORDER : kind;
                latestStep.put(draft.event().objectId(), Math.max(latest, draft.step()));
            }
            // A duplicate or a replay is the very same request as its original, planned earlier at the same index.
            Delivery delivery = draft.original() == null ? delivery(kind, draft.event(), sendAt)
                    : planned.get(drafts.indexOf(draft.original())).delivery();
            planned.add(new Planned(delivery, kind, kind.expectAccept(), sendAt));
        }
        return planned;
    }

    private Delivery delivery(FaultKind kind, Event event, long sendAt) {
        byte[] body = EventCodec.encode(event);
        byte[] signedBody = body;
        List<String> signWith = List.of(secrets.current());
        long t = sendAt - random.nextInt(MAX_STEP + 1);
        switch (kind) {
            // Re-spaced first and then signed, so it is a valid delivery of bytes that are not compact (P8).
            case RESPACED_BODY -> {
                body = EventCodec.respace(body);
                signedBody = body;
            }
            case ROLLED_SECRET -> signWith = random.nextBoolean() ? List.of(secrets.previous(), secrets.current())
                    : List.of(secrets.current(), secrets.previous());
            case WRONG_SECRET -> signWith = List.of(secrets.wrong());
            case TAMPERED_BODY -> signedBody = EventCodec.encode(new Event(event.id(), event.type(),
                    event.objectId(), event.noteId(), event.created() + 1));
            case STALE_REPLAY -> t = sendAt - MIN_SKEW_REJECTED - 1 - random.nextInt(MAX_STEP);
            case FUTURE_TIMESTAMP -> t = sendAt + MIN_SKEW_REJECTED + 1 + random.nextInt(MAX_STEP);
            default -> { }
        }
        String header = scheme.sign(signedBody, signWith, t);
        header = switch (kind) {
            case UNKNOWN_ENTRIES -> header.replace(",v1=", ",note=synthetic,v0=ignored,v1=") + ",trace=1";
            case V0_ONLY -> header.replace(",v1=", ",v0=");
            case MISSING_OR_MALFORMED_HEADER -> broken(header, t);
            default -> header;
        };
        String name = scheme.headerName().toLowerCase(Locale.ROOT);
        return new Delivery(body, header == null ? Map.of() : Map.of(name, header));
    }

    /** No header at all, a header without its t entry, or a header with an entry that has no equals sign. */
    private String broken(String header, long t) {
        return switch (random.nextInt(3)) {
            case 0 -> null;
            case 1 -> header.replace("t=" + t + ",", "");
            default -> header + ",broken";
        };
    }

    /** The SHA-256 over every delivery: kind, expectAccept, sendAt, headers in sorted key order, then the body. */
    public static String sha256(List<Planned> schedule) {
        MessageDigest sha256 = Hmac.newSha256Digest();
        for (Planned p : schedule) {
            byte[] body = p.delivery().body();
            String head = p.kind() + " " + p.expectAccept() + " " + p.sendAt() + " "
                    + new TreeMap<>(p.delivery().headers()) + " " + body.length + "\n";
            sha256.update(head.getBytes(StandardCharsets.UTF_8));
            sha256.update(body);
        }
        return HexFormat.of().formatHex(sha256.digest());
    }
}

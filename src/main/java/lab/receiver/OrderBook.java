package lab.receiver;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lab.event.Event;

/**
 * The state of every order: a set of facts, a set of note ids and a count of fulfilments.
 *
 * <p>apply is the one state change and it is idempotent: a fact or a note recorded twice changes nothing.
 * Because the state is made of sets, the order in which events are applied cannot change the result. The
 * created field of an event is not looked at.
 *
 * <p>The class is not final so that a receiver broken on purpose can replace the one fulfilment rule (fulfils).
 */
public class OrderBook {

    private enum Fact { CREATED, PAID, SHIPPED, DELIVERED }

    private static final class Order {
        private final Set<Fact> facts = EnumSet.noneOf(Fact.class);
        private final Set<String> notes = new TreeSet<>();
        private int fulfilments;
    }

    /** The key is the order id as written by ascii(), so the lines come out sorted. */
    private final Map<String, Order> orders = new TreeMap<>();

    /** True for the five event types that change an order. Any other type is acknowledged and ignored. */
    public static boolean knows(String type) {
        return Event.ORDER_NOTE_ADDED.equals(type) || factFor(type) != null;
    }

    public void apply(Event event) {
        if (!knows(event.type())) {
            return;
        }
        Order order = orders.computeIfAbsent(ascii(event.objectId()), id -> new Order());
        if (Event.ORDER_NOTE_ADDED.equals(event.type())) {
            order.notes.add(ascii(event.noteId()));
            return;
        }
        Fact fact = factFor(event.type());
        boolean firstTime = order.facts.add(fact);
        // Fulfilment is the one effect that must not happen twice, so it is tied to the first PAID only.
        if (fact == Fact.PAID && fulfils(firstTime)) {
            order.fulfilments++;
        }
    }

    /** True when a PAID event leads to a fulfilment. Here only the first PAID of an order does. */
    protected boolean fulfils(boolean firstPaid) {
        return firstPaid;
    }

    /** How many times the order was fulfilled: 0 for an order that is unpaid or not known. */
    public int fulfilments(String orderId) {
        Order order = orders.get(ascii(orderId));
        return order == null ? 0 : order.fulfilments;
    }

    /** True when the order has a note with this id. */
    public boolean hasNote(String orderId, String noteId) {
        Order order = orders.get(ascii(orderId));
        return order != null && order.notes.contains(ascii(noteId));
    }

    /** One line per order, sorted. For example: ord_1 facts=[CREATED, PAID] notes=[note_a, note_b] fulfilments=1 */
    public List<String> lines() {
        List<String> lines = new ArrayList<>();
        for (Map.Entry<String, Order> entry : orders.entrySet()) {
            Order order = entry.getValue();
            lines.add(entry.getKey() + " facts=" + order.facts + " notes=" + order.notes + " fulfilments="
                    + order.fulfilments);
        }
        return lines;
    }

    /** The SHA-256 of the lines, each followed by a line feed, as lowercase hex. Equal states, equal digests. */
    public String digest() {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            for (String line : lines()) {
                sha256.update((line + "\n").getBytes(StandardCharsets.US_ASCII));
            }
            return HexFormat.of().formatHex(sha256.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available in this JDK", e);
        }
    }

    private static Fact factFor(String type) {
        return switch (type) {
            case Event.ORDER_CREATED -> Fact.CREATED;
            case Event.ORDER_PAID -> Fact.PAID;
            case Event.ORDER_SHIPPED -> Fact.SHIPPED;
            case Event.ORDER_DELIVERED -> Fact.DELIVERED;
            case null, default -> null;
        };
    }

    /**
     * Writes an id so that a line is always plain ASCII and can be read back in one way only. ASCII letters,
     * digits, '_', '-' and '.' stay as they are. Any other character becomes a percent sign and four hex
     * digits, and an empty id becomes a lone percent sign. Two different ids never give the same text.
     */
    private static String ascii(String id) {
        StringBuilder out = new StringBuilder();
        for (char c : id.toCharArray()) {
            boolean plain = "_-.".indexOf(c) >= 0 || (c < 128 && Character.isLetterOrDigit(c));
            out.append(plain ? String.valueOf(c) : String.format(Locale.ROOT, "%%%04x", (int) c));
        }
        return out.isEmpty() ? "%" : out.toString();
    }
}

package lab.planted;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lab.check.ReceiverFactory;
import lab.event.Event;
import lab.receiver.Decision;
import lab.receiver.Delivery;
import lab.receiver.OrderBook;
import lab.receiver.Outcome;
import lab.receiver.ReferenceReceiver;

/**
 * Receivers broken on purpose after the signature step: in de-duplication, in how events change the state, and
 * in the answer. Each one is its own anonymous subclass of the reference receiver that replaces one step, so it
 * holds one fault and keeps the other steps. They were written after the checks were frozen (tag order), by a
 * separate agent that worked in a copy of the repo without the checks, the tests and the vectors (DECISIONS.md
 * T1). The full description of each is in planted/REGISTER.csv.
 */
final class HandlingFaults {

    /** The one-off lifecycle types in their usual order, for the last-write-wins receiver. */
    private static final List<String> STEPS = List.of(Event.ORDER_CREATED, Event.ORDER_PAID, Event.ORDER_SHIPPED,
            Event.ORDER_DELIVERED);

    private HandlingFaults() {
    }

    static List<Planted> receivers() {
        return List.of(
                // P07. Applies the event to the order book before the signature is checked, so a delivery that is
                // then rejected has already changed state.
                planted("P07-state-before-verify", "changes state before verifying", c -> new ReferenceReceiver(c) {
                    @Override
                    public Decision accept(Delivery delivery) {
                        try {
                            state().apply(parse(delivery.body()));
                        } catch (IllegalArgumentException e) {
                            // A body that cannot be read goes on to the normal path, which rejects it.
                        }
                        return super.accept(delivery);
                    }
                }),
                // P08. De-duplicates on the event id only, as the reference does, but fulfils on every paid event
                // and not only on the first, so a twin of a paid event (a new id for the same change) fulfils the
                // order a second time.
                planted("P08-twin-fulfils-twice", "fulfils on every paid event", c -> new ReferenceReceiver(c) {
                    private final OrderBook book = new OrderBook() {
                        @Override
                        protected boolean fulfils(boolean firstPaid) {
                            return true;
                        }
                    };

                    @Override
                    protected void applyOne(Event event) {
                        book.apply(event);
                    }

                    @Override
                    public OrderBook state() {
                        return book;
                    }
                }),
                // P09. A duplicate is an event whose type and object id were seen before, for every type. That key
                // is correct for one-off types and is one provider's own advice there. The fault is its use on the
                // repeatable order.note_added as well, so the second real note of an order is dropped.
                planted("P09-blanket-type-object-key", "blanket type and object key", c -> new ReferenceReceiver(c) {
                    private final Set<List<String>> seenKeys = new HashSet<>();

                    @Override
                    protected boolean isDuplicate(Event event) {
                        return !seenKeys.add(List.of(event.type(), event.objectId()));
                    }
                }),
                // P10. One status per order, overwritten by each lifecycle event in arrival order (last write
                // wins). The status stands for itself and every step before it, so an older event that arrives
                // late moves the order back and the later facts are lost.
                planted("P10-last-write-wins", "last write wins in arrival order", c -> new ReferenceReceiver(c) {
                    private final Map<String, Integer> status = new HashMap<>();
                    private final List<Event> others = new ArrayList<>();

                    @Override
                    protected void applyOne(Event event) {
                        int step = STEPS.indexOf(event.type());
                        if (step < 0) {
                            others.add(event);
                        } else {
                            status.put(event.objectId(), step);
                        }
                    }

                    @Override
                    public OrderBook state() {
                        OrderBook book = new OrderBook();
                        others.forEach(book::apply);
                        status.forEach((order, step) -> STEPS.subList(0, step + 1)
                                .forEach(type -> book.apply(new Event(order + "/" + type, type, order, null, 0L))));
                        return book;
                    }
                }),
                // P11. Answers a duplicate delivery with 409 Conflict, a 4xx, in place of acknowledging it.
                planted("P11-duplicate-gets-4xx", "answers a duplicate with 409", c -> new ReferenceReceiver(c) {
                    @Override
                    public Decision accept(Delivery delivery) {
                        Decision decision = super.accept(delivery);
                        boolean duplicate = decision.outcome() == Outcome.DUPLICATE_NOOP;
                        return duplicate ? new Decision(409, Outcome.REJECTED, "event id already seen") : decision;
                    }
                }),
                // P12. Rejects a validly signed event of a type it does not know with a 4xx, in place of
                // acknowledging and ignoring it.
                planted("P12-unknown-type-gets-4xx", "rejects an unknown event type", c -> new ReferenceReceiver(c) {
                    @Override
                    protected Event parse(byte[] body) {
                        Event event = super.parse(body);
                        if (!OrderBook.knows(event.type())) {
                            throw new IllegalArgumentException("unknown event type");
                        }
                        return event;
                    }
                }),
                // P13. Uses created as an ordering key: an event whose created is not later than that of the last
                // event applied to the same order is skipped as stale. An older event that arrives late is lost,
                // and of two different events with the same created only the first is applied.
                planted("P13-created-as-order-key", "created used as an order key", c -> new ReferenceReceiver(c) {
                    private final Map<String, Long> newest = new HashMap<>();

                    @Override
                    protected void applyOne(Event event) {
                        Long last = newest.get(event.objectId());
                        if (last == null || event.created() > last) {
                            newest.put(event.objectId(), event.created());
                            super.applyOne(event);
                        }
                    }
                }));
    }

    private static Planted planted(String id, String description, ReceiverFactory factory) {
        return new Planted(id, description, "separate-copy", factory);
    }
}

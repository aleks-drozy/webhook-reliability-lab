package lab.receiver;

/**
 * Something that takes webhook deliveries. It acknowledges first and works later: accept checks the delivery
 * and puts the event in a queue, drain applies the queue, and state shows only what has been drained.
 */
public interface Receiver {

    String name();

    /** Checks one delivery and answers it. A 2xx status acknowledges it and a 4xx status rejects it. */
    Decision accept(Delivery delivery);

    /** Applies every queued event, in the order of arrival, and empties the queue. */
    void drain();

    /** The orders as they stand after the last drain. */
    OrderBook state();
}

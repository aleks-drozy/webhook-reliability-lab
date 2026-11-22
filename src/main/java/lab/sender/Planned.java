package lab.sender;

import lab.receiver.Delivery;

/**
 * One delivery of a schedule: what is sent, the fault it carries, whether a correct receiver acknowledges it
 * (2xx) or rejects it (4xx), and the clock time in epoch seconds at which it is sent.
 */
public record Planned(Delivery delivery, FaultKind kind, boolean expectAccept, long sendAt) {
}

package lab.planted;

import lab.check.ReceiverFactory;

/**
 * A receiver broken on purpose, with one fault, or one of the correct receivers when the scoreboard counts their
 * false alarms. Authoring is separate-copy or same-folder for a planted receiver (spec section 8).
 */
public record Planted(String id, String description, String authoring, ReceiverFactory factory) {
}

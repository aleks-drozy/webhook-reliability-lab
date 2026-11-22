package lab.json;

/**
 * Thrown when the input is not a flat JSON object that this lab accepts.
 *
 * <p>The position is an index into the decoded text, counted from 0. For ASCII input that is the byte offset.
 * It extends IllegalArgumentException so that one catch covers a body that is not JSON and a body that is JSON
 * but not a valid event.
 */
public final class FlatJsonException extends IllegalArgumentException {

    private final int position;

    public FlatJsonException(String message, int position) {
        super(message + " at position " + position);
        this.position = position;
    }

    public int position() {
        return position;
    }
}

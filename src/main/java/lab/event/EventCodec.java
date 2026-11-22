package lab.event;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import lab.json.FlatJson;

/** Turns an Event into its JSON bytes and back. The key order is fixed: id, type, object_id, note_id, created. */
public final class EventCodec {

    private EventCodec() {
    }

    public static byte[] encode(Event event) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("id", event.id());
        fields.put("type", event.type());
        fields.put("object_id", event.objectId());
        fields.put("note_id", event.noteId());
        fields.put("created", event.created());
        return FlatJson.write(fields);
    }

    /**
     * Reads an event. Any type string is accepted, because a receiver must be able to read an event of a type
     * it does not know. Keys other than the five are ignored. Throws IllegalArgumentException (FlatJsonException
     * is one) when the body is not a flat JSON object or a field is missing or has the wrong type.
     */
    public static Event decode(byte[] body) {
        Map<String, Object> fields = FlatJson.parse(body);
        Object noteId = fields.get("note_id");
        boolean noteIdOk = fields.containsKey("note_id") && (noteId == null || noteId instanceof String);
        if (noteIdOk && fields.get("id") instanceof String id && fields.get("type") instanceof String type
                && fields.get("object_id") instanceof String objectId
                && fields.get("created") instanceof Long created) {
            return new Event(id, type, objectId, (String) noteId, created);
        }
        throw new IllegalArgumentException("an event field is missing or has the wrong type");
    }

    /** The same JSON with a space after every comma and colon between tokens. The lab's ids hold neither character. */
    public static byte[] respace(byte[] compactJson) {
        String text = new String(compactJson, StandardCharsets.US_ASCII);
        return text.replace(",\"", ", \"").replace("\":", "\": ").getBytes(StandardCharsets.US_ASCII);
    }
}

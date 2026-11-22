package lab.idem;

/**
 * What the store did with one call.
 *
 * <ul>
 * <li>EXECUTED: the key was new (or had expired), the operation ran once and its response was saved.
 * <li>REPLAYED: the key was saved for the same request. The saved response came back and nothing ran.
 * <li>MISMATCH_ERROR: the key was saved for a different request. An error, and nothing ran.
 * <li>IN_PROGRESS_CONFLICT: the operation for this key is still running. Nothing ran and nothing was saved.
 * <li>VALIDATION_NOT_SAVED: the request failed validation. Nothing ran and the key was not saved.
 * </ul>
 */
public enum IdemOutcome {
    EXECUTED, REPLAYED, MISMATCH_ERROR, IN_PROGRESS_CONFLICT, VALIDATION_NOT_SAVED
}

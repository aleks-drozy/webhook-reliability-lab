package lab.planted;

import java.util.List;

/**
 * One scoreboard line: CAUGHT, SURVIVED, DID_NOT_RUN or EQUIVALENT, the checks that returned FAIL, and the
 * prediction from planted/PREDICTIONS.csv ("none" when there is no prediction).
 */
public record ScoreRow(String id, String status, List<String> killingChecks, String predicted) {
}

package lab.check;

/** The result of one check. ERROR means the check could not finish, for example because the code under test threw. */
public enum Status {
    PASS, FAIL, ERROR
}

package ro.deiutzentertainment.nodefilesync.server;

/** Enrollment was refused; nothing was changed. */
public final class EnrollmentException extends Exception {

    public enum Reason {
        INVALID_NAME,
        INVALID_TOKEN
    }

    private final Reason reason;

    public EnrollmentException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}

package ro.deiutzentertainment.nodefilesync.core.error;

/** An environment setting has a value the program cannot use. */
public class SettingException extends IllegalArgumentException implements CodedError {

    public SettingException(String message) {
        super(message);
    }

    @Override
    public ErrorCode code() {
        return ErrorCode.BAD_SETTING;
    }
}

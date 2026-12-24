package ro.deiutzentertainment.nodefilesync.core.error;

/**
 * An exception that knows its error code. Its message stays plain; whoever prints it adds the code with
 * {@link ErrorCode#in(String)}.
 */
public interface CodedError {

    ErrorCode code();
}

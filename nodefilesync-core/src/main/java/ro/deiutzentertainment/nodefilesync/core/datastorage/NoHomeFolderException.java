package ro.deiutzentertainment.nodefilesync.core.datastorage;

import ro.deiutzentertainment.nodefilesync.core.error.CodedError;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

/** The user has no home folder, so there is no default place for the state folder. */
public class NoHomeFolderException extends IllegalStateException implements CodedError {

    public NoHomeFolderException(String message) {
        super(message);
    }

    @Override
    public ErrorCode code() {
        return ErrorCode.NO_HOME_FOLDER;
    }
}

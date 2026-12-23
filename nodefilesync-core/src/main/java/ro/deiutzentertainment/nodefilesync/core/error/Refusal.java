package ro.deiutzentertainment.nodefilesync.core.error;

/** Why a name, a path or a request is not accepted: the code to decide by and the reason to show. */
public record Refusal(ErrorCode code, String reason) {
}

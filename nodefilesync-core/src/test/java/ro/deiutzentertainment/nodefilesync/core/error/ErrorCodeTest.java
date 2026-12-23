package ro.deiutzentertainment.nodefilesync.core.error;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderNameRules;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every error has its own code, the documentation lists each one, and a code survives the way to a device. */
class ErrorCodeTest {

    private static final Path TABLE = Path.of("..", "docs", "TROUBLESHOOTING.md");

    private static final Map<Character, String> AREAS =
            Map.of('1', "SETUP", '2', "SYNC", '3', "SHARE", '4', "AGENT", '5', "SERVER");

    @Test
    @DisplayName("no two errors share a code")
    void codesAreUnique() {
        Set<String> ids = Arrays.stream(ErrorCode.values()).map(ErrorCode::id).collect(Collectors.toSet());
        assertEquals(ErrorCode.values().length, ids.size());
    }

    @Test
    @DisplayName("the word in a code fits its number")
    void areaFitsNumber() {
        for (ErrorCode code : ErrorCode.values()) {
            String[] parts = code.id().split("-");
            assertEquals(3, parts[1].length(), code.id());
            assertEquals(AREAS.get(parts[1].charAt(0)), parts[0], code.id());
        }
    }

    @Test
    @DisplayName("the troubleshooting page has exactly one row for each code, with the same words")
    void troubleshootingPageIsComplete() throws IOException {
        List<String> rows = Files.readAllLines(TABLE).stream()
                .filter(line -> line.matches("\\| [A-Z]+-\\d+ \\|.*")).toList();
        List<String> expected = Arrays.stream(ErrorCode.values())
                .map(c -> "| " + c.id() + " | " + c.meaning() + " | " + c.whatToDo() + " |").toList();
        assertEquals(expected, rows);
    }

    @Test
    @DisplayName("each reason to refuse a share name has its own code")
    void shareNameRefusalsDiffer() {
        List<Refusal> refusals = List.of(
                FolderNameRules.validate("", List.of()),
                FolderNameRules.validate("/a", List.of()),
                FolderNameRules.validate("a//b", List.of()),
                FolderNameRules.validate("con", List.of()),
                FolderNameRules.validate(".a", List.of()),
                FolderNameRules.validate("a".repeat(64), List.of()),
                FolderNameRules.validate("a", List.of("a")),
                FolderNameRules.validate("a/b", List.of("a")),
                FolderNameRules.validate("a", List.of("a/b")));
        assertEquals(refusals.size(), refusals.stream().map(Refusal::code).distinct().count(), refusals.toString());
    }

    @Test
    @DisplayName("the code the server sends is read back from the failed call")
    void codeTravelsWithTheCall() {
        StatusRuntimeException e = RemoteError.of(Status.UNAVAILABLE, ErrorCode.SHARE_BEING_MOVED, "moving");
        assertEquals(Optional.of(ErrorCode.SHARE_BEING_MOVED), RemoteError.code(e));
        assertEquals("moving", e.getStatus().getDescription());
    }

    @Test
    @DisplayName("a call without a code, or with one this version does not know, gives no code")
    void missingCode() {
        assertTrue(RemoteError.code(Status.UNAVAILABLE.asRuntimeException()).isEmpty());
        assertTrue(ErrorCode.of("SYNC-999").isEmpty());
    }

    @Test
    @DisplayName("the code stands at the end of the message")
    void codeInMessage() {
        assertEquals("cannot reach the server [SYNC-201]", ErrorCode.SERVER_UNREACHABLE.in("cannot reach the server"));
    }

    @Test
    @DisplayName("an exception's own code wins over the fallback")
    void codeOfException() {
        assertEquals(ErrorCode.BAD_SETTING,
                ErrorCode.of(new SettingException("x"), ErrorCode.COMMAND_FAILED));
        assertEquals(ErrorCode.COMMAND_FAILED, ErrorCode.of(new IOException("x"), ErrorCode.COMMAND_FAILED));
    }
}

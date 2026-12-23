package ro.deiutzentertainment.nodefilesync.core.folder;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FolderNameRulesTest {

    @Test
    void deepNamesAreAccepted() {
        assertNull(FolderNameRules.validate("project/in-sky", List.of()));
        assertNull(FolderNameRules.validate("project/clients/acme/2026", List.of()));
    }

    @Test
    void backslashIsStoredAsSlash() {
        assertEquals("project/in-sky", FolderNameRules.normalize("project\\in-sky"));
        assertNull(FolderNameRules.validate("project\\in-sky", List.of()));
    }

    @Test
    void leadingOrTrailingSeparatorIsRefused() {
        assertNotNull(FolderNameRules.validate("/project", List.of()));
        assertNotNull(FolderNameRules.validate("project/", List.of()));
        assertNotNull(FolderNameRules.validate("\\project", List.of()));
    }

    @Test
    void emptyPartIsRefused() {
        assertNotNull(FolderNameRules.validate("a//b", List.of()));
        assertNotNull(FolderNameRules.validate("a\\/b", List.of()));
    }

    @Test
    void dotAndDotDotPartsAreRefused() {
        assertNotNull(FolderNameRules.validate("a/./b", List.of()));
        assertNotNull(FolderNameRules.validate("a/../b", List.of()));
        assertNotNull(FolderNameRules.validate("../a", List.of()));
    }

    @Test
    void windowsRulesApplyToEveryPart() {
        for (String bad : List.of("a/CON", "CON/a", "a/docs./b", "a/what?/b", "a/b:c", "a/trail /b")) {
            String reason = FolderNameRules.validate(bad, List.of()).reason();
            assertNotNull(reason, bad);
            assertTrue(reason.startsWith("the share name"), reason);
        }
    }

    @Test
    void leadingDotIsRefusedInAnyPart() {
        assertNotNull(FolderNameRules.validate("a/.hidden", List.of()));
        assertNotNull(FolderNameRules.validate(".hidden/a", List.of()));
    }

    @Test
    void lengthLimitAppliesPerPartNotToTheWholeName() {
        String ok = "a".repeat(63);
        assertNull(FolderNameRules.validate(ok + "/" + ok + "/" + ok, List.of()));
        assertNotNull(FolderNameRules.validate(ok + "/" + "a".repeat(64), List.of()));
        assertNotNull(FolderNameRules.validate("a".repeat(64) + "/b", List.of()));
    }

    @Test
    void nameInsideAnExistingShareIsRefused() {
        String reason = FolderNameRules.validate("saves/rimworld/save1", List.of("saves/rimworld")).reason();
        assertNotNull(reason);
        assertTrue(reason.contains("inside"), reason);
    }

    @Test
    void nameContainingAnExistingShareIsRefused() {
        String reason = FolderNameRules.validate("saves", List.of("saves/rimworld")).reason();
        assertNotNull(reason);
        assertTrue(reason.contains("contains"), reason);
        assertNotNull(FolderNameRules.validate("saves/rimworld", List.of("saves/rimworld/save1")));
    }

    @Test
    void nestingIsDetectedIgnoringCase() {
        assertNotNull(FolderNameRules.validate("SAVES/RimWorld/x", List.of("saves/rimworld")));
        assertNotNull(FolderNameRules.validate("Saves", List.of("saves/rimworld")));
    }

    @Test
    void nestingIsDetectedAfterNormalisation() {
        String decomposed = "cafe\u0301";
        assertNotNull(FolderNameRules.validate("caf\u00e9/x", List.of(decomposed)));
        assertNotNull(FolderNameRules.validate("a\\b/c", List.of("a/b")));
    }

    @Test
    void siblingsSharingOnlyAPrefixAreAccepted() {
        assertNull(FolderNameRules.validate("saves/rimworld2", List.of("saves/rimworld")));
        assertNull(FolderNameRules.validate("saves2", List.of("saves/rimworld")));
        assertNull(FolderNameRules.validate("saves/minecraft", List.of("saves/rimworld")));
    }

    @Test
    void deepNameDifferingOnlyInCaseIsRefused() {
        String reason = FolderNameRules.validate("Project/In-Sky", List.of("project/in-sky")).reason();
        assertNotNull(reason);
        assertTrue(reason.contains("already exists"), reason);
    }

    @Test
    void deepNameEqualAfterNfcIsRefused() {
        String reason = FolderNameRules.validate("project/caf\u00e9", List.of("project/cafe\u0301")).reason();
        assertNotNull(reason);
        assertTrue(reason.contains("already exists"), reason);
    }
}

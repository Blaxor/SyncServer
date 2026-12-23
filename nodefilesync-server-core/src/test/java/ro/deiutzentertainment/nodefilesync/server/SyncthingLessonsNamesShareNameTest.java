package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsNamesShareNameTest {

    @Test
    void decomposedNameClashesWithExistingComposedName() {
        String reason = ShareNameRules.validate("café", List.of("café")).reason();
        assertNotNull(reason);
        assertTrue(reason.contains("already exists"), reason);
    }

    @Test
    void nameDifferingOnlyByCaseClashesWithExistingName() {
        assertNotNull(ShareNameRules.validate("photos", List.of("Photos")));
        assertNotNull(ShareNameRules.validate("Ärger", List.of("ärger")));
        assertNull(ShareNameRules.validate("photos2", List.of("Photos")));
    }

    @Test
    void normalizeGivesComposedFormAndKeepsEveryOtherCharacter() {
        assertEquals("café", ShareNameRules.normalize("café"));
        assertEquals("café", ShareNameRules.normalize("café"));
        assertEquals("😀 日本", ShareNameRules.normalize("😀 日本"));
    }

    @Test
    void windowsInvalidShareNamesAreRefusedWithTheRule() {
        for (String bad : List.of("a:b", "CON", "docs.", "docs ", "what?", "a/b:c")) {
            String reason = ShareNameRules.validate(bad, List.of()).reason();
            assertNotNull(reason, bad);
            assertTrue(reason.startsWith("the share name"), reason);
        }
    }

    @Test
    void shareNameLengthCountsCharactersNotBytes() {
        String sixtyThreeEmoji = "😀".repeat(63);
        assertNull(ShareNameRules.validate(sixtyThreeEmoji, List.of()));
        assertNotNull(ShareNameRules.validate(sixtyThreeEmoji + "😀", List.of()));
    }
}

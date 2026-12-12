package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ShareNameRulesTest {

    @Test
    void plainNameIsAccepted() {
        assertNull(ShareNameRules.validate("GameSaves", List.of()));
    }

    @Test
    void nameWithLeadingTrailingOrDoubledSeparatorIsRefused() {
        assertNotNull(ShareNameRules.validate("/a", List.of()));
        assertNotNull(ShareNameRules.validate("a/", List.of()));
        assertNotNull(ShareNameRules.validate("a//b", List.of()));
        assertNotNull(ShareNameRules.validate("a\\\\b", List.of()));
    }

    @Test
    void dotDotIsRefused() {
        assertNotNull(ShareNameRules.validate("..", List.of()));
    }

    @Test
    void emptyNameIsRefused() {
        assertNotNull(ShareNameRules.validate("", List.of()));
        assertNotNull(ShareNameRules.validate(null, List.of()));
    }

    @Test
    void windowsReservedNameIsRefused() {
        assertNotNull(ShareNameRules.validate("CON", List.of()));
        assertNotNull(ShareNameRules.validate("trailing.", List.of()));
    }

    @Test
    void leadingDotIsRefused() {
        assertNotNull(ShareNameRules.validate(".hidden", List.of()));
    }

    @Test
    void sixtyThreeCharactersAreAcceptedAndSixtyFourRefused() {
        assertNull(ShareNameRules.validate("a".repeat(63), List.of()));
        assertNotNull(ShareNameRules.validate("a".repeat(64), List.of()));
    }

    @Test
    void lengthIsCountedAfterNfcNormalisation() {
        // 62 plain letters plus "e" + combining acute: 64 chars decomposed, 63 after NFC.
        String decomposed = "a".repeat(62) + "é";
        assertNull(ShareNameRules.validate(decomposed, List.of()));
    }

    @Test
    void nameDifferingOnlyInCaseFromAnExistingShareIsRefused() {
        assertNotNull(ShareNameRules.validate("gamesaves", List.of("GameSaves")));
    }

    @Test
    void nameEqualAfterNfcToAnExistingShareIsRefused() {
        String composed = "café";
        String decomposed = "café";
        assertNotNull(ShareNameRules.validate(decomposed, List.of(composed)));
        assertNotNull(ShareNameRules.validate("CAFÉ", List.of(decomposed)));
    }

    @Test
    void differentNameIsAcceptedNextToExistingShares() {
        assertNull(ShareNameRules.validate("Docs", List.of("GameSaves", "Photos")));
    }

    @Test
    void normaliseReturnsNfcForm() {
        assertEquals("café", ShareNameRules.normalize("café"));
    }
}

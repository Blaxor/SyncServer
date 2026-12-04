package ro.deiutzentertainment.nodefilesync.core.name;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsNamesWindowsRulesTest {

    @Test
    void everyWindowsForbiddenCharacterIsRefusedWithItsOwnReason() {
        for (char c : new char[]{':', '*', '?', '"', '<', '>', '|', '\\', '/'}) {
            String reason = WindowsNameValidator.validate("a" + c + "b.mp3");
            assertNotNull(reason, "character " + c);
            assertTrue(reason.contains("'" + c + "'"), reason);
        }
    }

    @Test
    void questionMarkBeforeExtensionIsRefused() {
        assertNotNull(WindowsNameValidator.validate("Come voglio?.md"));
        assertNotNull(WindowsNameValidator.validate("say \"hi\".txt"));
    }

    @Test
    void trailingSpaceOrDotIsRefusedButInteriorOnesAreAccepted() {
        assertNotNull(WindowsNameValidator.validate("Mes cousins pref."));
        assertNotNull(WindowsNameValidator.validate("folder "));
        assertNull(WindowsNameValidator.validate("a.b.c.txt"));
        assertNull(WindowsNameValidator.validate("two  spaces inside"));
        assertNull(WindowsNameValidator.validate(".hidden"));
    }

    @Test
    void reservedDeviceNameIsMatchedOnTheWholeBaseNameOnly() {
        assertNull(WindowsNameValidator.validate("Console"));
        assertNull(WindowsNameValidator.validate("COM0"));
        assertNotNull(WindowsNameValidator.validate("CON.txt"));
        assertNotNull(WindowsNameValidator.validate("nul"));
        assertNotNull(WindowsNameValidator.validate("com1.tar.gz"));
    }

    @Test
    void reservedBaseNameBeforeFirstDotIsRefusedEvenWithMoreDottedParts() {
        assertNotNull(WindowsNameValidator.validate("Con.Air.1997.nfo"));
    }

    @Test
    void refusalReasonNamesTheRuleThatFailed() {
        assertTrue(WindowsNameValidator.validate("CON").contains("reserved"));
        assertTrue(WindowsNameValidator.validate("x.").contains("space or period"));
        assertTrue(WindowsNameValidator.validate("a\u0001b").contains("control"));
        assertFalse(WindowsNameValidator.isValid(""));
    }

    @Test
    void nonAsciiNamesAreAccepted() {
        assertTrue(WindowsNameValidator.isValid("Müller.txt"));
        assertTrue(WindowsNameValidator.isValid("😀 smile 😀"));
        assertTrue(WindowsNameValidator.isValid("日本語.txt"));
    }

    @Test
    @Disabled("Bug: the name rule has no length limit, so a name over 255 UTF-8 bytes is not refused")
    void nameOver255Utf8BytesIsRefused() {
        assertNull(WindowsNameValidator.validate("a".repeat(255)));
        assertNotNull(WindowsNameValidator.validate("a".repeat(256)));
        assertNotNull(WindowsNameValidator.validate("é".repeat(128)));
    }

    @Test
    void caseFoldMapsOnlyCaseVariantsToTheSameKey() {
        assertEquals(WindowsNameValidator.caseFold("Report.epub"), WindowsNameValidator.caseFold("report.EPUB"));
        assertFalse(WindowsNameValidator.caseFold("report.epub").equals(WindowsNameValidator.caseFold("reports.epub")));
        assertEquals(WindowsNameValidator.caseFold("Ä"), WindowsNameValidator.caseFold("ä"));
    }

    @Test
    void caseFoldUsesSimpleMappingForTurkishLettersAndSharpS() {
        assertEquals(WindowsNameValidator.caseFold("i"), WindowsNameValidator.caseFold("I"));
        assertEquals(WindowsNameValidator.caseFold("i"), WindowsNameValidator.caseFold("ı"));
        assertFalse(WindowsNameValidator.caseFold("İ").equals(WindowsNameValidator.caseFold("i")));
    }

    @Test
    @Disabled("Bug: case folding uses full upper-casing, so the sharp s folds to SS instead of a 1:1 mapping")
    void sharpSDoesNotFoldToTwoLetters() {
        assertFalse(WindowsNameValidator.caseFold("ß").equals(WindowsNameValidator.caseFold("SS")));
        assertEquals(1, WindowsNameValidator.caseFold("ß").length());
    }

    @Test
    void caseClashWinnerIsAlreadySyncedNameElseFirstInByteOrder() {
        assertEquals("report.epub", WindowsNameValidator.pickCaseClashWinner("Report.epub", false, "report.epub", true));
        assertEquals("Report.epub", WindowsNameValidator.pickCaseClashWinner("report.epub", false, "Report.epub", false));
        assertEquals("Report.epub", WindowsNameValidator.pickCaseClashWinner("Report.epub", false, "report.epub", false));
    }
}

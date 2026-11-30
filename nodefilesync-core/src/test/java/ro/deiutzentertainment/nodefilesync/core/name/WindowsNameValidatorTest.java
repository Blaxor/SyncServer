package ro.deiutzentertainment.nodefilesync.core.name;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class WindowsNameValidatorTest {

    @ParameterizedTest
    @ValueSource(strings = {"file.txt", "normal-name_1.2", ".git", "..hidden", "a", "文件.txt"})
    void validNamesPass(String name) {
        assertNull(WindowsNameValidator.validate(name));
    }

    @Test
    void dotAndDotDotAreRefused() {
        assertNotNull(WindowsNameValidator.validate("."));
        assertNotNull(WindowsNameValidator.validate(".."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"<", ">", ":", "\"", "|", "?", "*", "\\"})
    void forbiddenCharactersAreRefused(String badChar) {
        assertNotNull(WindowsNameValidator.validate("file" + badChar + "name"));
    }

    @Test
    void nulAndControlCharactersAreRefused() {
        assertNotNull(WindowsNameValidator.validate("file\u0000name"));
        assertNotNull(WindowsNameValidator.validate("file\u0001name"));
        assertNotNull(WindowsNameValidator.validate("file\u001Fname"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "CON", "PRN", "AUX", "NUL", "COM1", "COM9", "LPT1", "LPT9",
            "con", "Con.txt", "COM1.log",
            "COM¹", "COM²", "COM³", "LPT¹", "LPT²", "LPT³",
            "com¹.txt"
    })
    void reservedDeviceNamesAreRefused(String name) {
        assertNotNull(WindowsNameValidator.validate(name), name + " should be refused");
    }

    @Test
    void reservedNameLookalikesAreAllowed() {
        // "COM10" and "CONTACT" are not reserved names, only exact base-name matches are.
        assertNull(WindowsNameValidator.validate("COM10"));
        assertNull(WindowsNameValidator.validate("CONTACT.txt"));
    }

    @Test
    void trailingSpaceOrPeriodIsRefused() {
        assertNotNull(WindowsNameValidator.validate("file "));
        assertNotNull(WindowsNameValidator.validate("file."));
        assertNull(WindowsNameValidator.validate("file.txt"));
    }

    @Test
    void leadingPeriodIsFine() {
        assertNull(WindowsNameValidator.validate(".gitignore"));
    }

    @Test
    void caseFoldingIsUnicodeSimpleFolding() {
        assertEquals(WindowsNameValidator.caseFold("File.TXT"), WindowsNameValidator.caseFold("FILE.txt"));
    }

    @Test
    void caseClashPicksTheAlreadySyncedNameRegardlessOfByteOrder() {
        // "zeta" synced already beats "Alpha" which byte-order would otherwise prefer.
        String winner = WindowsNameValidator.pickCaseClashWinner("Alpha", false, "alpha", true);
        assertEquals("alpha", winner);
    }

    @Test
    void caseClashBetweenTwoNewNamesPicksFirstInByteOrder() {
        String winner = WindowsNameValidator.pickCaseClashWinner("Beta", false, "beta", false);
        // 'B' (0x42) < 'b' (0x62) in byte order.
        assertEquals("Beta", winner);
    }
}

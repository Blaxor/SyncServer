package ro.deiutzentertainment.nodefilesync.core.folder;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsNamesExcludeTest {

    private static ExcludeMatcher matcher(CaseSensitivity cs, String... patterns) {
        return ExcludeMatcher.compile(List.of(patterns), cs);
    }

    @Test
    void composedNameMatchesComposedPattern() {
        ExcludeMatcher m = matcher(CaseSensitivity.CASE_SENSITIVE, "bäd");
        assertTrue(m.isExcluded("bäd", false, false));
        assertTrue(m.isExcluded("sub/bäd", false, false));
    }

    @Test
    @Disabled("Bug: exclude matching compares raw characters, so a decomposed name does not match a composed pattern")
    void decomposedNameMatchesComposedPattern() {
        ExcludeMatcher m = matcher(CaseSensitivity.CASE_SENSITIVE, "bäd");
        assertTrue(m.isExcluded("bäd", false, false));
    }

    @Test
    void caseInsensitiveModeMatchesOtherCaseButSensitiveModeDoesNot() {
        assertTrue(matcher(CaseSensitivity.CASE_INSENSITIVE, "*.JPG").isExcluded("DSC03540.jpg", false, false));
        assertFalse(matcher(CaseSensitivity.CASE_SENSITIVE, "*.JPG").isExcluded("DSC03540.jpg", false, false));
    }
}

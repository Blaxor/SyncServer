package ro.deiutzentertainment.nodefilesync.core.folder;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsExcludesMatcherTest {

    private static ExcludeMatcher linux(String... patterns) {
        return ExcludeMatcher.compile(List.of(patterns), CaseSensitivity.CASE_SENSITIVE);
    }

    private static ExcludeMatcher windows(String... patterns) {
        return ExcludeMatcher.compile(List.of(patterns), CaseSensitivity.CASE_INSENSITIVE);
    }

    @Test
    void caretAndDollarMatchLiterally() {
        ExcludeMatcher m = linux("a^b$.txt");
        assertTrue(m.isExcluded("a^b$.txt", false, false));
        assertFalse(m.isExcluded("ab.txt", false, false));
    }

    @Test
    void bracesAndPlusAndParenthesesMatchLiterally() {
        ExcludeMatcher m = linux("x{a,b}(1)+.dat");
        assertTrue(m.isExcluded("x{a,b}(1)+.dat", false, false));
        assertFalse(m.isExcluded("xa(1)+.dat", false, false));
        assertFalse(m.isExcluded("xaa.dat", false, false));
    }

    @Test
    void escapedBracketsExcludeOnlyTheLiteralBracketName() {
        ExcludeMatcher m = linux("\\[myfolder\\]/");
        assertTrue(m.isExcluded("[myfolder]", true, false));
        assertFalse(m.isExcluded("myfolder", true, false));
        assertFalse(m.isExcluded("m", true, false));
    }

    @Disabled("Bug: pattern normalizer turns a backslash before [ or ] into a path separator, so escaped brackets no longer match the literal bracket name")
    @Test
    void escapedBracketsSurviveNormalizationAndStillMatchLiterally() {
        String stored = ExcludePatternNormalizer.normalize("\\[myfolder\\]/");
        ExcludeMatcher m = linux(stored);
        assertTrue(m.isExcluded("[myfolder]", true, false));
        assertFalse(m.isExcluded("myfolder", true, false));
    }

    @Test
    void escapedStarMatchesOnlyALiteralStar() {
        ExcludeMatcher m = linux("a\\*b");
        assertTrue(m.isExcluded("a*b", false, false));
        assertFalse(m.isExcluded("axb", false, false));
    }

    @Test
    void patternWithoutSlashMatchesInSubdirectories() {
        ExcludeMatcher m = linux("Thumbs.db");
        assertTrue(m.isExcluded("Thumbs.db", false, false));
        assertTrue(m.isExcluded("a/b/c/Thumbs.db", false, false));
    }

    @Test
    void caseInsensitiveNameMatchesNestedUppercaseFile() {
        ExcludeMatcher m = windows("thumbs.db");
        assertTrue(m.isExcluded("pics/THUMBS.DB", false, false));
        assertTrue(m.isExcluded("Thumbs.db", false, false));
    }

    @Test
    void caseSensitiveModeKeepsCaseDifferencesVisible() {
        ExcludeMatcher m = linux("thumbs.db");
        assertFalse(m.isExcluded("THUMBS.DB", false, false));
    }

    @Test
    void sameRulesGiveSameResultOnBothPlatformsForExactCase() {
        String[] rules = {"*", "!.env", "!keep/"};
        ExcludeMatcher lin = linux(rules);
        ExcludeMatcher win = windows(rules);
        for (String path : new String[]{"a.txt", ".env", "sub/x", "keep"}) {
            assertTrue(lin.isExcluded(path, false, false) == win.isExcluded(path, false, false), path);
        }
        assertFalse(lin.isExcluded(".env", false, false));
    }

    @Test
    void windowsModeMatchesMixedCaseRulesAndNames() {
        ExcludeMatcher m = windows("Foo.TXT", "[A-C]x.bin");
        assertTrue(m.isExcluded("foo.txt", false, false));
        assertTrue(m.isExcluded("bX.BIN", false, false));
    }

    @Test
    void invalidCharacterRangeFailsLoudlyOnCompile() {
        assertThrows(RuntimeException.class, () -> linux("[z-a]"));
    }

    @Test
    void unclosedBracketIsTreatedAsLiteralText() {
        ExcludeMatcher m = linux("a[b");
        assertTrue(m.isExcluded("a[b", false, false));
        assertFalse(m.isExcluded("ab", false, false));
    }

    @Test
    void oddPatternsLoadAndMatchWithoutException() {
        for (String p : new String[]{"!", "/", "!/", "\\", "//", "**", "***", "/**/", "!!", "*/", "a/"}) {
            ExcludeMatcher m = assertDoesNotThrow(() -> linux(p), p);
            assertDoesNotThrow(() -> m.isExcluded("a/b.txt", false, false), p);
            assertDoesNotThrow(() -> m.isExcluded("a", true, false), p);
        }
    }

    @Test
    void emptyAndBlankLinesAreSkipped() {
        ExcludeMatcher m = linux("", "   ", "*.log");
        assertTrue(m.isExcluded("a.log", false, false));
        assertFalse(m.isExcluded("a.txt", false, false));
    }

    @Test
    void emptyPathDoesNotThrow() {
        assertDoesNotThrow(() -> linux("*").isExcluded("", false, false));
    }

    @Test
    void leadingSpaceInPatternIsKept() {
        ExcludeMatcher m = linux(" note.txt");
        assertTrue(m.isExcluded(" note.txt", false, false));
        assertFalse(m.isExcluded("note.txt", false, false));
    }

    @Test
    void escapedLeadingSpaceSurvivesNormalizationAndMatches() {
        String stored = ExcludePatternNormalizer.normalize("\\ note.txt");
        ExcludeMatcher m = linux(stored);
        assertTrue(m.isExcluded(" note.txt", false, false));
        assertFalse(m.isExcluded("note.txt", false, false));
    }

    @Test
    void hashDirectoryPatternExcludesItsChildren() {
        ExcludeMatcher m = linux("\\#snapshots/");
        assertTrue(m.isExcluded("#snapshots", true, false));
        assertTrue(m.isExcluded("#snapshots/foo", false, false));
        assertTrue(m.isExcluded("#snapshots/deep/foo", false, false));
    }

    @Test
    void singleStarDoesNotCrossDirectoryLevels() {
        ExcludeMatcher m = linux("/*.test");
        assertTrue(m.isExcluded("abc.test", false, false));
        assertFalse(m.isExcluded("directory/abc.test", false, false));
    }

    @Test
    void doubleStarSlashMatchesNestedFilesAndTopLevelFiles() {
        ExcludeMatcher m = linux("**/*.test");
        assertTrue(m.isExcluded("abc.test", false, false));
        assertTrue(m.isExcluded("directory/abc.test", false, false));
        assertTrue(m.isExcluded("a/b/c/abc.test", false, false));
    }

    @Test
    void middleDoubleStarMatchesZeroOrMoreDirectories() {
        ExcludeMatcher m = linux("a/**/b");
        assertTrue(m.isExcluded("a/b", false, false));
        assertTrue(m.isExcluded("a/x/b", false, false));
        assertTrue(m.isExcluded("a/x/y/b", false, false));
        assertFalse(m.isExcluded("x/a/b", false, false));
    }

    @Test
    void braceAlternationIsNotExpandedLikeAGlob() {
        ExcludeMatcher m = linux("*.{jpg,png}");
        assertFalse(m.isExcluded("a.jpg", false, false));
        assertTrue(m.isExcluded("a.{jpg,png}", false, false));
    }

    @Test
    void bareStarExcludesNestedFilesAtEveryDepth() {
        ExcludeMatcher m = linux("*");
        assertTrue(m.isExcluded("a.txt", false, false));
        assertTrue(m.isExcluded("d/e/f.txt", false, false));
        assertTrue(m.isExcluded("d", true, false));
    }

    @Test
    void reincludeUnderBareStarRestoresFileAtAnyDepthOnlyWhenParentsAreVisible() {
        ExcludeMatcher m = linux("*", "!.env");
        assertFalse(m.isExcluded(".env", false, false));
        assertTrue(m.isExcluded("sub/.env", false, false));
    }

    @Test
    void excludedParentBlocksReincludeOfChild() {
        ExcludeMatcher m = linux("foo/", "!foo/keep.txt");
        assertTrue(m.isExcluded("foo/keep.txt", false, false));
        assertTrue(m.isExcluded("foo/other.txt", false, false));
    }

    @Test
    void reincludeThenExcludeAllKeepsEverythingExcludedBelowAnExcludedParent() {
        ExcludeMatcher m = linux("!*.mp4", "*");
        assertTrue(m.isExcluded("clips", true, false));
        assertTrue(m.isExcluded("clips/a.mp4", false, false));
        assertTrue(m.isExcluded("a.mp4", false, false));
    }

    @Test
    void rereincludedDirectoryExposesItsChildren() {
        ExcludeMatcher m = linux("*", "!/a/", "!/a/b/", "!/a/b/**");
        assertFalse(m.isExcluded("a", true, false));
        assertFalse(m.isExcluded("a/b", true, false));
        assertFalse(m.isExcluded("a/b/c/new.txt", false, false));
        assertTrue(m.isExcluded("z/new.txt", false, false));
    }

    @Test
    void reincludeOfAnchoredDirectoryUnderWildcardKeepsDirectoryVisible() {
        ExcludeMatcher m = linux("*", "!/a/", "!/a/b");
        assertFalse(m.isExcluded("a", true, false));
        assertFalse(m.isExcluded("a/b", false, false));
        assertTrue(m.isExcluded("a/c", false, false));
    }

    @Test
    void reincludeOfDirectoryWithoutItsParentDoesNotLeak() {
        ExcludeMatcher m = linux("*", "!/a/b");
        assertTrue(m.isExcluded("a", true, false));
        assertTrue(m.isExcluded("a/b", true, false));
        assertTrue(m.isExcluded("a/b/c/new.txt", false, false));
    }

    @Test
    void ruleOrderDecidesTheOutcome() {
        assertFalse(linux("*.log", "!a.log").isExcluded("a.log", false, false));
        assertTrue(linux("!a.log", "*.log").isExcluded("a.log", false, false));
    }

    @Test
    void anchoredAndRelativeFormsMatchTheSamePath() {
        assertTrue(linux("/dir/file.txt").isExcluded("dir/file.txt", false, false));
        assertTrue(linux("dir/file.txt").isExcluded("dir/file.txt", false, false));
        assertFalse(linux("/dir/file.txt").isExcluded("x/dir/file.txt", false, false));
    }

    @Test
    void anchoredDirectoryPatternExcludesWholeSubtreeOnlyAtRoot() {
        ExcludeMatcher m = linux("/@eaDir/");
        assertTrue(m.isExcluded("@eaDir", true, false));
        assertTrue(m.isExcluded("@eaDir/x/y.jpg", false, false));
        assertFalse(m.isExcluded("pics/@eaDir", true, false));
    }

    @Test
    void unanchoredDirectoryPatternExcludesSubtreeAtAnyDepth() {
        ExcludeMatcher m = linux("@eaDir/");
        assertTrue(m.isExcluded("pics/2020/@eaDir", true, false));
        assertTrue(m.isExcluded("pics/2020/@eaDir/x.jpg", false, false));
    }

    @Test
    void directoryOnlyPatternDoesNotExcludeAFileWithTheSameName() {
        assertFalse(linux("cache/").isExcluded("cache", false, false));
    }

    @Test
    void noPatternsExcludeNothingByDefault() {
        ExcludeMatcher m = linux();
        assertFalse(m.isExcluded(".git", true, false));
        assertFalse(m.isExcluded(".DS_Store", false, false));
    }

    @Test
    void versionControlAndJunkRulesExcludeTheirTargetsWhenListed() {
        ExcludeMatcher m = linux(".git/", ".svn/", ".DS_Store", "Thumbs.db");
        assertTrue(m.isExcluded(".git", true, false));
        assertTrue(m.isExcluded(".git/objects/ab/cd", false, false));
        assertTrue(m.isExcluded("proj/.svn/entries", false, false));
        assertTrue(m.isExcluded("a/.DS_Store", false, false));
        assertTrue(m.isExcluded("a/Thumbs.db", false, false));
        assertFalse(m.isExcluded("a/.gitignore", false, false));
    }

    @Test
    void decideReportsTheDecidingPattern() {
        ExcludeMatcher m = linux("*.log", "!keep.log");
        assertTrue("*.log".equals(m.decide("a.log", false, false).winningPattern()));
        assertTrue("!keep.log".equals(m.decide("keep.log", false, false).winningPattern()));
        assertTrue(m.decide("a.txt", false, false).winningPattern() == null);
    }

    @Test
    void nonAsciiLiteralPatternMatchesTheSameNameInTheSameForm() {
        ExcludeMatcher m = linux("caf\u00e9*.txt");
        assertTrue(m.isExcluded("caf\u00e9 menu.txt", false, false));
        assertFalse(m.isExcluded("cafe menu.txt", false, false));
    }

    @Disabled("Bug: a pattern typed in decomposed Unicode form never matches the composed form of the same name")
    @Test
    void decomposedPatternMatchesComposedName() {
        ExcludeMatcher m = linux("cafe\u0301*.txt");
        assertTrue(m.isExcluded("caf\u00e9 menu.txt", false, false));
    }

    @Disabled("Bug: a pattern typed in composed Unicode form never matches a decomposed file name")
    @Test
    void composedPatternMatchesDecomposedName() {
        ExcludeMatcher m = linux("caf\u00e9*.txt");
        assertTrue(m.isExcluded("cafe\u0301 menu.txt", false, false));
    }

    @Test
    void symlinkToExcludedDirectoryNameIsMatchedAsAFileNotAsFolder() {
        ExcludeMatcher m = linux("data/");
        assertFalse(m.isExcluded("data", true, true));
    }

    @Test
    void largeRuleSetStillDecidesQuickly() {
        String[] rules = new String[2000];
        for (int i = 0; i < rules.length; i++) {
            rules[i] = "skip" + i + "/*.tmp";
        }
        ExcludeMatcher m = linux(rules);
        long start = System.nanoTime();
        for (int i = 0; i < 2000; i++) {
            m.isExcluded("data/dir" + i + "/file.bin", false, false);
        }
        assertTrue((System.nanoTime() - start) / 1_000_000 < 5000);
    }
}

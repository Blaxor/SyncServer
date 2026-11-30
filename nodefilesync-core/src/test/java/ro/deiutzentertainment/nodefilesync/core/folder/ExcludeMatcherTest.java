package ro.deiutzentertainment.nodefilesync.core.folder;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExcludeMatcherTest {

    private static ExcludeMatcher matcher(CaseSensitivity caseSensitivity, String... patterns) {
        return ExcludeMatcher.compile(List.of(patterns), caseSensitivity);
    }

    private static ExcludeMatcher matcher(String... patterns) {
        return matcher(CaseSensitivity.CASE_SENSITIVE, patterns);
    }

    @Test
    void simplePatternExcludesMatchingFile() {
        ExcludeMatcher m = matcher("*.log");
        assertTrue(m.isExcluded("app.log", false, false));
        assertFalse(m.isExcluded("app.txt", false, false));
    }

    @Test
    void lastMatchingPatternWins_laterIncludeBeatsEarlierExclude() {
        ExcludeMatcher m = matcher("*.log", "!keep.log");
        assertTrue(m.isExcluded("app.log", false, false));
        assertFalse(m.isExcluded("keep.log", false, false));
    }

    @Test
    void lastMatchingPatternWins_laterExcludeBeatsEarlierInclude() {
        ExcludeMatcher m = matcher("!keep.log", "*.log");
        assertTrue(m.isExcluded("keep.log", false, false));
    }

    @Test
    void negationCannotReachInsideAnExcludedParentDirectory() {
        ExcludeMatcher m = matcher("build/", "!build/keep.txt");
        // "build" itself is excluded (dir-only pattern matches it as a directory)...
        assertTrue(m.isExcluded("build", true, false));
        // ...so nothing under it can be re-included, even with a more specific "!" rule.
        assertTrue(m.isExcluded("build/keep.txt", false, false));
    }

    @Test
    void negationWorksWhenParentDirectoryIsNotItselfExcluded() {
        // "dir/*" excludes everything directly inside dir, but dir itself is never matched.
        ExcludeMatcher m = matcher("dir/*", "!dir/keep.txt");
        assertFalse(m.isExcluded("dir", true, false));
        assertTrue(m.isExcluded("dir/other.txt", false, false));
        assertFalse(m.isExcluded("dir/keep.txt", false, false));
    }

    @Test
    void trailingSlashMatchesDirectoriesOnly() {
        ExcludeMatcher m = matcher("target/");
        assertTrue(m.isExcluded("target", true, false));
        assertFalse(m.isExcluded("target", false, false));
    }

    @Test
    void trailingSlashPatternNeverMatchesASymlinkEvenToADirectory() {
        ExcludeMatcher m = matcher("target/");
        assertFalse(m.isExcluded("target", true, true));
    }

    @Test
    void symlinkCanStillBeExcludedByAFilePattern() {
        ExcludeMatcher m = matcher("link");
        assertTrue(m.isExcluded("link", false, true));
    }

    @Test
    void noSlashPatternMatchesBasenameAtAnyDepth() {
        ExcludeMatcher m = matcher("*.tmp");
        assertTrue(m.isExcluded("a.tmp", false, false));
        assertTrue(m.isExcluded("sub/dir/a.tmp", false, false));
    }

    @Test
    void leadingSlashAnchorsToFolderRoot() {
        ExcludeMatcher m = matcher("/root-only.txt");
        assertTrue(m.isExcluded("root-only.txt", false, false));
        assertFalse(m.isExcluded("sub/root-only.txt", false, false));
    }

    @Test
    void doubleStarMatchesAcrossDirectories() {
        ExcludeMatcher m = matcher("a/**/z.txt");
        assertTrue(m.isExcluded("a/z.txt", false, false));
        assertTrue(m.isExcluded("a/b/c/z.txt", false, false));
        assertFalse(m.isExcluded("a/b/c/y.txt", false, false));
    }

    @Test
    void caseInsensitiveOnWindowsMatchesEitherCase() {
        ExcludeMatcher m = matcher(CaseSensitivity.CASE_INSENSITIVE, "*.LOG");
        assertTrue(m.isExcluded("app.log", false, false));
    }

    @Test
    void caseSensitiveOnLinuxRequiresExactCase() {
        ExcludeMatcher m = matcher(CaseSensitivity.CASE_SENSITIVE, "*.LOG");
        assertFalse(m.isExcluded("app.log", false, false));
        assertTrue(m.isExcluded("app.LOG", false, false));
    }

    @Test
    void blankAndCommentLinesAreIgnored() {
        ExcludeMatcher m = matcher("", "   ", "#comment", "*.log");
        assertTrue(m.isExcluded("app.log", false, false));
    }

    @Test
    void escapedHashIsALiteralPatternNotAComment() {
        ExcludeMatcher m = matcher("\\#file.txt");
        assertTrue(m.isExcluded("#file.txt", false, false));
    }
}

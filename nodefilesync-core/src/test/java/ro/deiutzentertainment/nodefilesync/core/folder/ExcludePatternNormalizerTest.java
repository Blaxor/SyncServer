package ro.deiutzentertainment.nodefilesync.core.folder;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExcludePatternNormalizerTest {

    @Test
    void typedBackslashBecomesForwardSlash() {
        assertEquals("dir/sub/file.txt", ExcludePatternNormalizer.normalize("dir\\sub\\file.txt"));
    }

    @Test
    void gitignoreHashEscapeIsKept() {
        assertEquals("\\#notacomment", ExcludePatternNormalizer.normalize("\\#notacomment"));
    }

    @Test
    void gitignoreBangEscapeIsKept() {
        assertEquals("\\!important", ExcludePatternNormalizer.normalize("\\!important"));
    }

    @Test
    void gitignoreTrailingSpaceEscapeIsKept() {
        assertEquals("file\\ ", ExcludePatternNormalizer.normalize("file\\ "));
    }

    @Test
    void escapedBackslashIsKept() {
        assertEquals("a\\\\b", ExcludePatternNormalizer.normalize("a\\\\b"));
    }

    @Test
    void trailingLoneBackslashBecomesSlash() {
        assertEquals("dir/", ExcludePatternNormalizer.normalize("dir\\"));
    }

    @Test
    void mixedSeparatorsAndEscapesInOnePattern() {
        // "dir\sub\\#file" -> backslash-separators become slashes, the escaped backslash (\\) is kept.
        assertEquals("dir/sub\\\\#file", ExcludePatternNormalizer.normalize("dir\\sub\\\\#file"));
    }
}

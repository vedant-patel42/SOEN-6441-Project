package models;

import org.junit.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

/**
 * Unit tests for WordStats.
 *
 * @author Ajita Jane Antony Vincent
 */
public class WordStatsTest {

    private final WordStats wordStats = new WordStats();

    /**
     * Creates a sample Mastodon post for testing.
     *
     * @param content post content
     * @return a Post object
     */
    private Post createPost(String content) {
        return new Post(
                "1",
                "user",
                "User",
                Instant.now(),
                "en",
                content,
                "",
                "public"
        );
    }

    /**
     * Tests word frequency counting across multiple posts.
     */
    @Test
    public void testCountsWordsAcrossPosts() {
        List<Post> posts = Arrays.asList(
                createPost("Java is great. Java is powerful."),
                createPost("I love Java programming.")
        );

        Map<String, Long> result =
                wordStats.calculateWordStats(posts);

        assertEquals(Long.valueOf(3), result.get("java"));
        assertEquals(Long.valueOf(2), result.get("is"));
        assertEquals(Long.valueOf(1), result.get("great"));
        assertEquals(Long.valueOf(1), result.get("powerful"));
        assertEquals(Long.valueOf(1), result.get("programming"));
    }

    /**
     * Tests that words are counted without case sensitivity.
     */
    @Test
    public void testIgnoresCapitalization() {
        List<Post> posts = List.of(
                createPost("Java JAVA java")
        );

        Map<String, Long> result =
                wordStats.calculateWordStats(posts);

        assertEquals(Long.valueOf(3), result.get("java"));
    }

    /**
     * Tests that punctuation is removed.
     */
    @Test
    public void testIgnoresPunctuation() {
        List<Post> posts = List.of(
                createPost("Hello, world! Hello.")
        );

        Map<String, Long> result =
                wordStats.calculateWordStats(posts);

        assertEquals(Long.valueOf(2), result.get("hello"));
        assertEquals(Long.valueOf(1), result.get("world"));
    }

    /**
     * Tests sorting by frequency in descending order.
     */
    @Test
    public void testSortsByFrequencyDescending() {
        List<Post> posts = List.of(
                createPost("apple banana apple orange banana apple")
        );

        Map<String, Long> result =
                wordStats.calculateWordStats(posts);

        assertEquals(
                List.of("apple", "banana", "orange"),
                List.copyOf(result.keySet())
        );
    }

    /**
     * Tests alphabetical sorting when frequencies are equal.
     */
    @Test
    public void testAlphabeticalOrderForEqualFrequencies() {
        List<Post> posts = List.of(
                createPost("banana apple orange")
        );

        Map<String, Long> result =
                wordStats.calculateWordStats(posts);

        assertEquals(
                List.of("apple", "banana", "orange"),
                List.copyOf(result.keySet())
        );
    }

    /**
     * Tests handling of a null post list.
     */
    @Test
    public void testNullPostList() {
        assertTrue(wordStats.calculateWordStats(null).isEmpty());
    }

    /**
     * Tests handling of an empty post list.
     */
    @Test
    public void testEmptyPostList() {
        assertTrue(wordStats.calculateWordStats(List.of()).isEmpty());
    }

    /**
     * Tests that null posts are ignored.
     */
    @Test
    public void testIgnoresNullPosts() {
        List<Post> posts = Arrays.asList(
                null,
                createPost("Java Java")
        );

        Map<String, Long> result =
                wordStats.calculateWordStats(posts);

        assertEquals(Long.valueOf(2), result.get("java"));
    }

    /**
     * Tests handling of blank post content.
     */
    @Test
    public void testBlankContent() {
        List<Post> posts = List.of(
                createPost("   "),
                createPost("")
        );

        assertTrue(wordStats.calculateWordStats(posts).isEmpty());
    }

    /**
     * Tests that common words are included in the statistics.
     */
    @Test
    public void testIncludesCommonWords() {
        List<Post> posts = List.of(
                createPost("the cat is on the mat")
        );

        Map<String, Long> result =
                wordStats.calculateWordStats(posts);

        assertEquals(Long.valueOf(2), result.get("the"));
        assertEquals(Long.valueOf(1), result.get("is"));
        assertEquals(Long.valueOf(1), result.get("on"));
    }

    /**
     * Tests counting words containing Unicode letters.
     */
    @Test
    public void testUnicodeWords() {
        List<Post> posts = List.of(
                createPost("café café résumé")
        );

        Map<String, Long> result =
                wordStats.calculateWordStats(posts);

        assertEquals(Long.valueOf(2), result.get("café"));
        assertEquals(Long.valueOf(1), result.get("résumé"));
    }
}

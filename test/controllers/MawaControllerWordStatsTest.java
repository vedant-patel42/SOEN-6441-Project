package controllers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static play.test.Helpers.contentAsString;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import models.PageCursor;
import models.Post;
import models.WordStats;
import org.junit.Before;
import org.junit.Test;
import play.mvc.Result;
import services.MastodonClient;
import services.MastodonConfig;
import services.MastodonServiceImpl;
import services.SearchCache;
import services.analysis.AuthorAnalyzer;
import services.analysis.ReadabilityAnalyzer;
import services.analysis.SentimentAnalyzer;
import services.analysis.StatisticsAnalyzer;

/**
 * Unit tests for {@link MawaController#wordStats(String)}, the word statistics
 * action (individual part: word statistics).
 *
 * <p>{@link models.WordStats} is tested separately; these tests cover the
 * controller action, which section 5.6 requires for every action. The action's
 * own decisions are the ones partitioned here: whether the hashtag is valid,
 * and whether the hashtag has been searched yet.</p>
 *
 * <p>The mocked client and configuration mean no test reaches the network
 * (section 5.6). The cache and the analysers are the real ones, so these tests
 * also prove the section 5.3 property that the page reads from the cache: the
 * client is called once by the search and never again.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "JUnit and
 * Mockito tests for a Play controller action rendering cached word frequencies,
 * partitioned by hashtag validity and cache state". Reviewed by the author.</p>
 *
 * @author Ajita Jane Antony Vincent
 */
public class MawaControllerWordStatsTest {

    /** Mocked Mastodon client; the word statistics action never asks it for anything. */
    private MastodonClient client;

    /** Mocked configuration. */
    private MastodonConfig config;

    /** Controller under test. */
    private MawaController controller;

    /**
     * Builds a post carrying the given text.
     *
     * @param id   status id; distinct ids matter because the cache
     *             de-duplicates posts by id
     * @param text plain-text content
     * @return the post
     */
    private static Post post(String id, String text) {
        return new Post(id, "someone", "Someone", Instant.EPOCH, "en",
                text, "https://example.com/" + id, "public");
    }

    /** Creates the controller with a configured token and the real cache. */
    @Before
    public void setUp() {
        client = mock(MastodonClient.class);
        config = mock(MastodonConfig.class);
        when(config.isConfigured()).thenReturn(true);
        when(config.getPageSize()).thenReturn(2);
        SentimentAnalyzer sentiment = new SentimentAnalyzer();
        controller = new MawaController(
                config,
                new MastodonServiceImpl(client, new SearchCache()),
                new ReadabilityAnalyzer(),
                new StatisticsAnalyzer(sentiment),
                sentiment,
                new AuthorAnalyzer(),
                new WordStats());
    }

    /**
     * Makes the mocked client answer any fetch with the given posts.
     *
     * @param posts posts to return
     */
    private void answer(List<Post> posts) {
        when(client.fetchHashtagTimeline(anyString(), any(PageCursor.class)))
                .thenReturn(CompletableFuture.completedFuture(posts));
    }

    /**
     * Runs an action and returns the finished result.
     *
     * @param action the action's completion stage
     * @return the result
     */
    private static Result run(CompletionStage<Result> action) {
        return action.toCompletableFuture().join();
    }

    /**
     * A hashtag that has been searched renders its word frequencies, most
     * frequent first, and issues no further API request.
     *
     * <p>"java is fun" and "java is great" give java 2, is 2, fun 1, great 1,
     * so the two counts of 2 must appear before the two counts of 1.</p>
     */
    @Test
    public void showsWordFrequenciesForASearchedHashtag() {
        answer(List.of(post("20", "java is fun"), post("10", "java is great")));
        run(controller.search("java"));

        Result result = run(controller.wordStats("java"));
        String html = contentAsString(result);

        assertEquals(200, result.status());
        assertTrue(html.contains("Word Statistics"));
        assertTrue(html.contains("Hashtag: #java"));
        assertTrue(html.contains("java"));
        assertTrue(html.contains("great"));
        assertTrue(html.indexOf("fun") > html.indexOf("java"));
        verify(client, times(1)).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /**
     * The page reads from the cache, so it makes no API call of its own
     * (section 5.3).
     */
    @Test
    public void wordStatsPageMakesNoApiCall() {
        answer(List.of(post("20", "java is fun")));
        run(controller.search("java"));

        verify(client, times(1)).fetchHashtagTimeline(anyString(), any(PageCursor.class));

        run(controller.wordStats("java"));
        run(controller.wordStats("java"));

        verify(client, times(1)).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /**
     * Partition: the hashtag has not been searched, which happens when the page
     * is opened directly or after a restart. The action answers 404 with an
     * explanation rather than an empty table, and never calls Mastodon.
     */
    @Test
    public void unsearchedHashtagYieldsNotFound() {
        Result result = run(controller.wordStats("java"));

        assertEquals(404, result.status());
        assertTrue(contentAsString(result).contains("Please search for this hashtag first."));
        verify(client, never()).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /**
     * Partition: a hashtag searched under different capitalisation is still
     * found, because the controller normalises the hashtag to lower case before
     * using it as a cache key. Mastodon tags are case-insensitive, so
     * {@code #Java} and {@code #java} are one timeline.
     */
    @Test
    public void hashtagCapitalisationDoesNotAffectTheLookup() {
        answer(List.of(post("20", "java is fun")));
        run(controller.search("Java"));

        Result result = run(controller.wordStats("JAVA"));

        assertEquals(200, result.status());
        assertTrue(contentAsString(result).contains("java"));
    }

    /** Partition: surrounding whitespace is trimmed before the lookup. */
    @Test
    public void surroundingWhitespaceIsTrimmed() {
        answer(List.of(post("20", "java is fun")));
        run(controller.search("java"));

        assertEquals(200, run(controller.wordStats("  java  ")).status());
    }

    /** Partition: a null hashtag is rejected, and Mastodon is never called. */
    @Test
    public void nullHashtagYieldsBadRequest() {
        Result result = run(controller.wordStats(null));

        assertEquals(400, result.status());
        assertTrue(contentAsString(result).contains("Please enter a valid hashtag."));
        verify(client, never()).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /** Partition: a blank hashtag fails the pattern, which requires one character. */
    @Test
    public void blankHashtagYieldsBadRequest() {
        Result result = run(controller.wordStats("   "));

        assertEquals(400, result.status());
        verify(client, never()).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /** Partition: a hashtag containing characters Mastodon does not permit. */
    @Test
    public void invalidCharactersYieldBadRequest() {
        Result result = run(controller.wordStats("#java!"));

        assertEquals(400, result.status());
        verify(client, never()).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /**
     * Partition: a searched hashtag whose posts contain no words at all, so the
     * analyser returns an empty map and the template shows its empty state
     * rather than a table with no rows.
     */
    @Test
    public void postsWithoutWordsShowTheEmptyState() {
        answer(List.of(post("20", "   "), post("10", "")));
        run(controller.search("java"));

        Result result = run(controller.wordStats("java"));
        String html = contentAsString(result);

        assertEquals(200, result.status());
        assertTrue(html.contains("No words found."));
        assertFalse(html.contains("<th>Frequency</th>"));
    }

    /**
     * Word frequencies cover every page retrieved, not only the most recent
     * one, because the action reads the cache's per-hashtag accumulation.
     *
     * <p>This is what section 5.3 means by a cache that "stores the information
     * to execute the different individual tasks".</p>
     */
    @Test
    public void countsSpanEveryPageRetrieved() {
        answer(List.of(post("20", "java"), post("19", "java")));
        run(controller.search("java"));

        answer(List.of(post("10", "java"), post("9", "scala")));
        run(controller.search("java", "19", "", 2));

        Result result = run(controller.wordStats("java"));
        String html = contentAsString(result);

        assertEquals(200, result.status());
        assertTrue(html.contains("scala"));
        assertTrue(html.indexOf("scala") > html.indexOf("java"));
    }
}

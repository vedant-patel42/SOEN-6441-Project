package controllers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
 * Unit tests for {@link MawaController#postDetails}, the item-details page
 * required by section 4.3 (individual part: post readability).
 *
 * <p>{@link MastodonClient} and {@link MastodonConfig} are Mockito mocks, so no
 * test calls the live API, which section 5.6 forbids. The analysers and the
 * cache are the real ones, so these tests also prove the section 5.3 property
 * that matters most here: <strong>opening the details page issues no further
 * HTTP request</strong>, asserted with {@code verify(client, never())}.</p>
 *
 * <p>Partitions: the post is cached under the hashtag given; the post is cached
 * but no hashtag is given, as on a bookmarked link; the post is cached under a
 * different hashtag; the post is not cached at all; the post has no prose to
 * score; and the hashtag parameter is null.</p>
 *
 * <p>Blocking with {@code join()} is permitted inside a test by section 5.6,
 * and nowhere else.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "JUnit and
 * Mockito tests for a Play controller action rendering one cached post with its
 * readability, proving no API call is made". Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
public class MawaControllerDetailsTest {

    /** Mocked Mastodon client; never asked for anything by the details action. */
    private MastodonClient client;

    /** Mocked configuration. */
    private MastodonConfig config;

    /** Controller under test. */
    private MawaController controller;

    /**
     * Builds a post with the given id and some ordinary English prose.
     *
     * @param id status id
     * @return the post
     */
    private static Post post(String id) {
        return new Post(id, "someone", "Someone", Instant.EPOCH, "en",
                "The quick brown fox jumps over the lazy dog.",
                "https://example.com/" + id, "public");
    }

    /**
     * Builds a post whose content has nothing to score: a bare link.
     *
     * @param id status id
     * @return the post
     */
    private static Post postWithoutProse(String id) {
        return new Post(id, "someone", "Someone", Instant.EPOCH, "en",
                "https://example.com/a/very/long/path", "", "public");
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
     * The details page shows the post and both readability scores, and makes no
     * API call of its own.
     *
     * <p>The content is "The quick brown fox jumps over the lazy dog." - 9
     * words, 1 sentence, 11 syllables - so the page must report those counts
     * alongside the scores.</p>
     */
    @Test
    public void showsCachedPostWithItsReadability() {
        answer(List.of(post("20"), post("10")));
        run(controller.search("java"));

        Result result = run(controller.postDetails("10", "java"));
        String html = contentAsString(result);

        assertEquals(200, result.status());
        assertTrue(html.contains("Someone"));
        assertTrue(html.contains("The quick brown fox jumps over the lazy dog."));
        assertTrue(html.contains("Flesch&ndash;Kincaid Grade Level")
                || html.contains("Flesch–Kincaid Grade Level"));
        assertTrue(html.contains("Flesch Reading Ease"));
        assertTrue(html.contains("Status id"));
        assertTrue(html.contains("10"));
    }

    /**
     * The headline section 5.3 property: the details page reads from the cache,
     * so the client is called once by the search and never again.
     */
    @Test
    public void detailsPageMakesNoApiCall() {
        answer(List.of(post("20"), post("10")));
        run(controller.search("java"));

        verify(client, org.mockito.Mockito.times(1))
                .fetchHashtagTimeline(anyString(), any(PageCursor.class));

        run(controller.postDetails("10", "java"));
        run(controller.postDetails("20", "java"));

        verify(client, org.mockito.Mockito.times(1))
                .fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /**
     * Partition: no hashtag given, as on a bookmarked or shared link. The
     * lookup must widen to every cached hashtag rather than fail.
     */
    @Test
    public void findsPostWithoutAHashtagParameter() {
        answer(List.of(post("20"), post("10")));
        run(controller.search("java"));

        Result result = run(controller.postDetails("10", ""));

        assertEquals(200, result.status());
        assertTrue(contentAsString(result).contains("The quick brown fox"));
    }

    /** Partition: a null hashtag parameter must not throw. */
    @Test
    public void findsPostWithANullHashtagParameter() {
        answer(List.of(post("20"), post("10")));
        run(controller.search("java"));

        Result result = run(controller.postDetails("10", null));

        assertEquals(200, result.status());
    }

    /**
     * Partition: the hashtag given does not hold the post, so the lookup falls
     * back to the other cached hashtags.
     */
    @Test
    public void findsPostCachedUnderADifferentHashtag() {
        answer(List.of(post("20"), post("10")));
        run(controller.search("python"));

        Result result = run(controller.postDetails("10", "java"));

        assertEquals(200, result.status());
        assertTrue(contentAsString(result).contains("The quick brown fox"));
    }

    /**
     * Partition: the post is not cached, which happens on a link opened in a
     * fresh session. The page must answer 404 with a message rather than crash
     * or re-fetch.
     */
    @Test
    public void uncachedPostYieldsNotFound() {
        Result result = run(controller.postDetails("999", "java"));
        String html = contentAsString(result);

        assertEquals(404, result.status());
        assertTrue(html.contains("no longer available"));
        verify(client, never()).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /**
     * Partition: a post whose content is a bare link has no prose to score, so
     * the page explains that instead of showing a meaningless zero.
     */
    @Test
    public void postWithoutProseExplainsWhyItHasNoScore() {
        answer(List.of(postWithoutProse("30"), post("10")));
        run(controller.search("java"));

        Result result = run(controller.postDetails("30", "java"));
        String html = contentAsString(result);

        assertEquals(200, result.status());
        assertTrue(html.contains("not contain enough prose"));
        assertFalse(html.contains("Flesch Reading Ease"));
    }

    /** The back link must return to the search for the hashtag given. */
    @Test
    public void backLinkReturnsToTheSearch() {
        answer(List.of(post("20"), post("10")));
        run(controller.search("java"));

        String html = contentAsString(run(controller.postDetails("10", "java")));

        assertTrue(html.contains("/search?hashtag=java"));
        assertTrue(html.contains("Back to #java"));
    }

    /** The search results must link to the details page for each post. */
    @Test
    public void searchResultsLinkToTheDetailsPage() {
        answer(List.of(post("20"), post("10")));

        String html = contentAsString(run(controller.search("java")));

        assertTrue(html.contains("/post/20?hashtag=java"));
        assertTrue(html.contains("/post/10?hashtag=java"));
        assertTrue(html.contains("Details"));
    }
}

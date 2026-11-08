package controllers;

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
import services.analysis.ReadabilityAnalyzer;
import services.analysis.AuthorAnalyzer;
import services.analysis.SentimentAnalyzer;
import services.analysis.StatisticsAnalyzer;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;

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

/**
 * Unit tests for the paging behaviour of {@link MawaController#search}.
 *
 * <p>{@link MastodonClient} and {@link MastodonConfig} are Mockito mocks, so the
 * live API is never called; the analysers are the real ones. The page size is
 * 2, so two posts make a full page. Partitions: first page via the
 * one-argument action, a later page reached with max id, invalid paging
 * values, a short last page, a blank hashtag, and no access token. Each test
 * checks the exact cursor passed to the client and the exact links in the
 * rendered page.</p>
 *
 * @author Om Patel
 */
public class MawaControllerPaginationTest {

    /** Mocked Mastodon client. */
    private MastodonClient client;

    /** Mocked configuration. */
    private MastodonConfig config;

    /** Controller under test. */
    private MawaController controller;

    /**
     * Builds a post with the given id and some text.
     *
     * @param id status id
     * @return the post
     * @author Om Patel
     */
    private static Post post(String id) {
        return new Post(id, "acct", "Name", Instant.EPOCH, "en",
                "The quick brown fox jumps over the lazy dog.", "", "public");
    }

    /**
     * Creates the controller with a configured token and a page size of 2.
     *
     * @author Om Patel
     */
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
     * @author Om Patel
     */
    private void answer(List<Post> posts) {
        when(client.fetchHashtagTimeline(anyString(), any(PageCursor.class)))
                .thenReturn(CompletableFuture.completedFuture(posts));
    }

    /**
     * Runs an action and returns the result (blocking is allowed in tests).
     *
     * @param action the action's completion stage
     * @return the finished result
     * @author Om Patel
     */
    private static Result run(java.util.concurrent.CompletionStage<Result> action) {
        return action.toCompletableFuture().join();
    }

    /**
     * The one-argument action fetches the first page; Previous is greyed out and Next points older.
     *
     * @author Om Patel
     */
    @Test
    public void firstPageHasNextOnly() {
        answer(List.of(post("20"), post("10")));

        Result result = run(controller.search(" java "));
        String html = contentAsString(result);

        assertEquals(200, result.status());
        verify(client).fetchHashtagTimeline("java", PageCursor.first());
        assertTrue(html.contains("Page 1"));
        assertFalse(html.contains("rel=\"prev\""));
        assertTrue(html.contains("href=\"/search?hashtag=java&amp;maxId=10&amp;page=2\""));
    }

    /**
     * Page 3 reached with max id: Previous uses the first post's id, Next the last one's.
     *
     * @author Om Patel
     */
    @Test
    public void laterPageHasBothLinks() {
        answer(List.of(post("8"), post("7")));

        Result result = run(controller.search("java", "9", "", 3));
        String html = contentAsString(result);

        assertEquals(200, result.status());
        verify(client).fetchHashtagTimeline("java", PageCursor.of("9", "", 3));
        assertTrue(html.contains("Page 3"));
        assertTrue(html.contains("href=\"/search?hashtag=java&amp;minId=8&amp;page=2\""));
        assertTrue(html.contains("href=\"/search?hashtag=java&amp;maxId=7&amp;page=4\""));
    }

    /**
     * Page 2 with a short result: Previous returns to the plain first page and Next is greyed out.
     *
     * @author Om Patel
     */
    @Test
    public void shortSecondPageIsLastPage() {
        answer(List.of(post("5")));

        String html = contentAsString(run(controller.search("java", "6", "", 2)));

        assertTrue(html.contains("Page 2"));
        assertTrue(html.contains("rel=\"prev\" href=\"/search?hashtag=java\""));
        assertFalse(html.contains("rel=\"next\""));
    }

    /**
     * Invalid paging values from the URL fall back to the first page.
     *
     * @author Om Patel
     */
    @Test
    public void invalidPagingValuesGiveFirstPage() {
        answer(List.of(post("20")));

        String html = contentAsString(run(controller.search("java", "x1", "y2", 9)));

        verify(client).fetchHashtagTimeline("java", PageCursor.first());
        assertTrue(html.contains("Page 1"));
    }

    /**
     * A blank hashtag shows the form again and never calls Mastodon.
     *
     * @author Om Patel
     */
    @Test
    public void blankHashtagDoesNotFetch() {
        Result result = run(controller.search("  ", "9", "", 2));

        assertEquals(400, result.status());
        assertTrue(contentAsString(result).contains("Please enter a hashtag."));
        verify(client, never()).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /**
     * A null hashtag is treated like a blank one.
     *
     * @author Om Patel
     */
    @Test
    public void nullHashtagDoesNotFetch() {
        Result result = run(controller.search(null));

        assertTrue(contentAsString(result).contains("Please enter a hashtag."));
        verify(client, never()).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /**
     * Without an access token the form explains what to set, and Mastodon is not called.
     *
     * @author Om Patel
     */
    @Test
    public void missingTokenDoesNotFetch() {
        when(config.isConfigured()).thenReturn(false);

        Result result = run(controller.search("java", "9", "", 2));

        assertTrue(contentAsString(result).contains("No Mastodon access token is configured."));
        verify(client, never()).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /**
     * The home page renders without calling Mastodon.
     *
     * @author Om Patel
     */
    @Test
    public void indexShowsForm() {
        Result result = run(controller.index());

        assertEquals(200, result.status());
        assertTrue(contentAsString(result).contains("name=\"hashtag\""));
        verify(client, never()).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }
}

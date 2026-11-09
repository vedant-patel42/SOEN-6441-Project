package controllers;

import models.PageCursor;
import models.WordStats;
import org.junit.Before;
import org.junit.Test;
import play.mvc.Result;
import services.*;
import services.analysis.AuthorAnalyzer;
import services.analysis.ReadabilityAnalyzer;
import services.analysis.SentimentAnalyzer;
import services.analysis.StatisticsAnalyzer;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static play.test.Helpers.contentAsString;

/**
 * Unit tests for the error handling in {@link MawaController#search} (section 5.2).
 *
 * <p>{@link MastodonClient} is a Mockito mock made to fail in each way the
 * application must survive; the analysers are the real ones but are never
 * reached on a failure. Partitions: an authentication failure, an unreachable
 * service, and malformed data. Each test asserts the exact HTTP status and that
 * the page shows a meaningful message rather than a stack trace.</p>
 *
 * @author Vatsal Raviya
 */
public class MawaControllerErrorTest {

    /** Mocked Mastodon client, made to fail per test. */
    private MastodonClient client;

    /** Controller under test. */
    private MawaController controller;

    /**
     * Creates the controller with a configured token and real analysers.
     *
     * @author Vatsal Raviya
     */
    @Before
    public void setUp() {
        client = mock(MastodonClient.class);
        MastodonConfig config = mock(MastodonConfig.class);
        when(config.isConfigured()).thenReturn(true);
        when(config.getPageSize()).thenReturn(2);
        SentimentAnalyzer sentiment = new SentimentAnalyzer();
        controller = new MawaController(config, new MastodonServiceImpl(client, new SearchCache()), new ReadabilityAnalyzer(),
                new StatisticsAnalyzer(sentiment), sentiment, new AuthorAnalyzer(),new WordStats());
    }

    /**
     * Makes the mocked client fail every fetch with the given error.
     *
     * @param error the failure to report
     * @author Vatsal Raviya
     */
    private void failWith(Throwable error) {
        when(client.fetchHashtagTimeline(anyString(), any(PageCursor.class)))
                .thenReturn(CompletableFuture.failedFuture(error));
    }

    /**
     * Runs an action and returns the result (blocking is allowed in tests).
     *
     * @param action the action's completion stage
     * @return the finished result
     * @author Vatsal Raviya
     */
    private static Result run(CompletionStage<Result> action) {
        return action.toCompletableFuture().join();
    }

    /**
     * An authentication failure (wrapped in a CompletionException) gives HTTP 500.
     *
     * @author Vatsal Raviya
     */
    @Test
    public void authFailureIsServerError() {
        failWith(new CompletionException(new MastodonAuthException("401")));

        Result result = run(controller.search("java"));

        assertEquals(500, result.status());
        assertTrue(contentAsString(result).contains("Authentication with Mastodon failed"));
    }

    /**
     * An unreachable service gives HTTP 502 and a retry message.
     *
     * @author Vatsal Raviya
     */
    @Test
    public void serviceFailureIsBadGateway() {
        failWith(new MastodonServiceException("down"));

        Result result = run(controller.search("java"));

        assertEquals(502, result.status());
        assertTrue(contentAsString(result).contains("Unable to retrieve posts from Mastodon"));
    }

    /**
     * Malformed data gives HTTP 502 and an unexpected-response message.
     *
     * @author Vatsal Raviya
     */
    @Test
    public void malformedDataIsBadGateway() {
        failWith(new MalformedPostException("bad"));

        Result result = run(controller.search("java"));

        assertEquals(502, result.status());
        assertTrue(contentAsString(result).contains("unexpected response"));
    }

    /**
     * Partition: a hashtag containing characters Mastodon's tag timeline does
     * not accept.
     *
     * <p>The search box is the path a user types into, so an invalid tag must
     * come back as a 400 with an explanation rather than reaching the API and
     * returning an empty page. {@code authors} and {@code wordStats} already
     * behave this way; this test pins the same behaviour for {@code search}.</p>
     *
     * @author Vedant Patel
     */
    @Test
    public void invalidHashtagIsBadRequest() {
        Result result = run(controller.search("java!"));

        assertEquals(400, result.status());
        assertTrue(contentAsString(result).contains("Please enter a valid hashtag"));
    }
}

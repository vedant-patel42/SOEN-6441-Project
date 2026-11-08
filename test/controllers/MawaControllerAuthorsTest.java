package controllers;

import models.PageCursor;
import models.Post;
import org.junit.Test;
import play.Application;
import play.inject.guice.GuiceApplicationBuilder;
import play.mvc.Http;
import play.mvc.Result;
import play.test.WithApplication;
import services.MastodonAuthException;
import services.MastodonClient;
import services.MastodonConfig;
import services.MastodonServiceException;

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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static play.inject.Bindings.bind;
import static play.test.Helpers.GET;
import static play.test.Helpers.contentAsString;
import static play.test.Helpers.fakeRequest;
import static play.test.Helpers.route;

/**
 * Tests for {@link MawaController#authors(String)} (individual task 4.3 d).
 *
 * <p>A Play application is started with Guice overrides that replace
 * {@link MastodonClient} and {@link MastodonConfig} with Mockito mocks, so the live
 * Mastodon API is never called. Partitions: valid hashtag with posts, valid hashtag
 * with surrounding spaces, valid hashtag without posts, null / blank / invalid hashtag,
 * missing access token, rejected access token, and an unreachable Mastodon.</p>
 *
 * <p>Posts are requested through {@code MastodonService}, which calls the
 * client's two-argument {@code fetchHashtagTimeline(String, PageCursor)}. The
 * stubs and verifications below therefore use that overload; stubbing the
 * one-argument convenience method would leave the two-argument one unstubbed,
 * and Mockito would return {@code null} from it.</p>
 *
 * <p>GenAI disclosure: drafted with Claude (Anthropic), reviewed by the author.</p>
 *
 * @author Jeyasurya Chandrasekaran
 */
public class MawaControllerAuthorsTest extends WithApplication {

    /** Mocked Mastodon client; never reaches the network. */
    private final MastodonClient client = mock(MastodonClient.class);

    /** Mocked configuration; reports a configured token unless a test says otherwise. */
    private final MastodonConfig config = mock(MastodonConfig.class);

    /** Two posts by alice and one by bob, so the ranking has an expected order. */
    private final List<Post> posts = List.of(post("alice"), post("alice"), post("bob"));

    /**
     * Starts the application with the Mastodon client and configuration replaced by mocks.
     *
     * @return the test application
     * @author Jeyasurya Chandrasekaran
     */
    @Override
    protected Application provideApplication() {
        when(config.isConfigured()).thenReturn(true);
        return new GuiceApplicationBuilder()
                .overrides(bind(MastodonClient.class).toInstance(client))
                .overrides(bind(MastodonConfig.class).toInstance(config))
                .build();
    }

    /**
     * Returns the controller instance created by the application's injector.
     *
     * @return the controller under test
     * @author Jeyasurya Chandrasekaran
     */
    private MawaController controller() {
        return app.injector().instanceOf(MawaController.class);
    }

    /**
     * Builds a test post by the given author.
     *
     * @param acct author account
     * @return a post
     * @author Jeyasurya Chandrasekaran
     */
    private static Post post(String acct) {
        return new Post("1", acct, acct, Instant.parse("2026-11-05T10:00:00Z"), "en",
                "text", "https://mastodon.social/@x/1", "public");
    }

    /**
     * Valid hashtag through the route: 200, authors in ranked order, one Mastodon call.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void authors_validHashtagViaRoute_returnsRankedAuthors() {
        when(client.fetchHashtagTimeline(anyString(), any(PageCursor.class)))
                .thenReturn(CompletableFuture.completedFuture(posts));

        Http.RequestBuilder request = fakeRequest(GET, "/authors/java");
        Result result = route(app, request);

        assertEquals(200, result.status());
        String html = contentAsString(result);
        assertTrue(html.contains("Top authors for #java"));
        assertTrue(html.contains("2 authors"));
        assertTrue(html.indexOf("@alice") < html.indexOf("@bob"));   // alice (2) before bob (1)
        verify(client, times(1)).fetchHashtagTimeline("java", PageCursor.first());
    }

    /**
     * Surrounding spaces are trimmed before Mastodon is queried.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void authors_hashtagWithSpaces_isTrimmed() {
        when(client.fetchHashtagTimeline(anyString(), any(PageCursor.class)))
                .thenReturn(CompletableFuture.completedFuture(List.of(post("alice"))));

        Result result = controller().authors("  java ").toCompletableFuture().join();

        assertEquals(200, result.status());
        assertTrue(contentAsString(result).contains("1 author"));
        verify(client, times(1)).fetchHashtagTimeline("java", PageCursor.first());
    }

    /**
     * Valid hashtag without posts: 200 with the empty-state message.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void authors_noPosts_showsEmptyMessage() {
        when(client.fetchHashtagTimeline(anyString(), any(PageCursor.class)))
                .thenReturn(CompletableFuture.completedFuture(List.of()));

        Result result = controller().authors("zzz").toCompletableFuture().join();

        assertEquals(200, result.status());
        assertTrue(contentAsString(result).contains("No posts were found for #zzz."));
    }

    /**
     * Null hashtag: 400 with a message, Mastodon never queried.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void authors_nullHashtag_returns400() {
        Result result = controller().authors(null).toCompletableFuture().join();

        assertEquals(400, result.status());
        assertTrue(contentAsString(result).contains("Please enter a valid hashtag"));
        verify(client, never()).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /**
     * Blank hashtag: 400, Mastodon never queried.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void authors_blankHashtag_returns400() {
        Result result = controller().authors("   ").toCompletableFuture().join();

        assertEquals(400, result.status());
        assertTrue(contentAsString(result).contains("Please enter a valid hashtag"));
        verify(client, never()).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /**
     * Hashtag with forbidden characters (a '#' and '!'): 400, Mastodon never queried.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void authors_invalidCharacters_returns400() {
        Result result = controller().authors("#java!").toCompletableFuture().join();

        assertEquals(400, result.status());
        verify(client, never()).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /**
     * Missing access token: 500 with the configuration message, Mastodon never queried.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void authors_notConfigured_returns500() {
        when(config.isConfigured()).thenReturn(false);

        Result result = controller().authors("java").toCompletableFuture().join();

        assertEquals(500, result.status());
        assertTrue(contentAsString(result).contains("No Mastodon access token is configured"));
        verify(client, never()).fetchHashtagTimeline(anyString(), any(PageCursor.class));
    }

    /**
     * Rejected access token: 500 with the shared authentication message.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void authors_authFails_returns500() {
        when(client.fetchHashtagTimeline(anyString(), any(PageCursor.class)))
                .thenReturn(CompletableFuture.failedFuture(new MastodonAuthException("401")));

        Result result = controller().authors("java").toCompletableFuture().join();

        assertEquals(500, result.status());
        assertTrue(contentAsString(result).contains("Authentication with Mastodon failed"));
    }

    /**
     * Unreachable Mastodon: 502 with a friendly message and no stack trace.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void authors_mastodonUnreachable_returns502() {
        when(client.fetchHashtagTimeline(anyString(), any(PageCursor.class)))
                .thenReturn(CompletableFuture.failedFuture(
                        new MastodonServiceException("connection refused")));

        Result result = controller().authors("java").toCompletableFuture().join();

        assertEquals(502, result.status());
        String html = contentAsString(result);
        assertTrue(html.contains("Unable to retrieve posts from Mastodon"));
        assertFalse(html.contains("connection refused"));
    }
}

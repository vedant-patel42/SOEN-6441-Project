package services;

import com.fasterxml.jackson.databind.JsonNode;
import models.PageCursor;
import models.Post;
import org.junit.Before;
import org.junit.Test;
import play.libs.Json;
import play.libs.ws.WSClient;
import play.libs.ws.WSRequest;
import play.libs.ws.WSResponse;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the paging part of {@link MastodonClient} (section 5.1).
 *
 * <p>The live Mastodon API is never called: {@link WSClient} and
 * {@link WSRequest} are Mockito mocks, and the "response" is a fixed JSON
 * array. Partitions of the cursor: first page (no id), max id only, min id
 * only. Each test checks the exact query parameters sent and the exact post
 * ids returned.</p>
 *
 * @author Om Patel
 */
public class MastodonClientPaginationTest {

    /** Mocked Play HTTP client. */
    private WSClient ws;

    /** Mocked request; every builder method returns the same mock. */
    private WSRequest request;

    /** Client under test. */
    private MastodonClient client;

    /**
     * Wires the client to mocks that answer with two posts (ids 20 and 10).
     *
     * @author Om Patel
     */
    @Before
    public void setUp() {
        ws = mock(WSClient.class);
        request = mock(WSRequest.class, RETURNS_SELF);
        WSResponse response = mock(WSResponse.class);
        MastodonConfig config = mock(MastodonConfig.class);

        when(config.getInstance()).thenReturn("https://mastodon.example");
        when(config.getAccessToken()).thenReturn("test-token");
        when(config.getPageSize()).thenReturn(40);
        when(config.getTimeOutMs()).thenReturn(5000);

        JsonNode body = Json.parse("[{\"id\":\"20\",\"content\":\"<p>b</p>\"},"
                + "{\"id\":\"10\",\"content\":\"<p>a</p>\"}]");
        when(response.asJson()).thenReturn(body);
        when(response.getStatus()).thenReturn(200);
        when(ws.url(anyString())).thenReturn(request);
        when(request.get()).thenReturn(CompletableFuture.completedFuture(response));

        client = new MastodonRestClient(ws, config);
    }

    /**
     * Returns the ids of the posts a fetch produced (blocking is allowed in tests).
     *
     * @param posts the posts returned by the client
     * @return their ids, in order
     * @author Om Patel
     */
    private static List<String> ids(List<Post> posts) {
        return posts.stream().map(Post::getId).collect(Collectors.toList());
    }

    /**
     * The first page sends only the limit: no max_id and no min_id.
     *
     * @author Om Patel
     */
    @Test
    public void firstPageSendsNoCursor() {
        List<Post> posts = client.fetchHashtagTimeline("java", PageCursor.first())
                .toCompletableFuture().join();

        assertEquals(List.of("20", "10"), ids(posts));
        verify(ws).url("https://mastodon.example/api/v1/timelines/tag/java");
        verify(request).addHeader("Authorization", "Bearer test-token");
        verify(request).addQueryParameter("limit", "40");
        verify(request).setRequestTimeout(Duration.ofMillis(5000));
        verify(request, never()).addQueryParameter(eq("max_id"), anyString());
        verify(request, never()).addQueryParameter(eq("min_id"), anyString());
    }

    /**
     * The one-argument method is the first page, and the hashtag is URL-encoded.
     *
     * @author Om Patel
     */
    @Test
    public void oneArgumentMethodIsFirstPage() {
        List<Post> posts = client.fetchHashtagTimeline("c++").toCompletableFuture().join();

        assertEquals(List.of("20", "10"), ids(posts));
        verify(ws).url("https://mastodon.example/api/v1/timelines/tag/c%2B%2B");
        verify(request, never()).addQueryParameter(eq("max_id"), anyString());
        verify(request, never()).addQueryParameter(eq("min_id"), anyString());
    }

    /**
     * A max-id cursor ("Next") sends max_id and not min_id.
     *
     * @author Om Patel
     */
    @Test
    public void maxIdCursorSendsMaxId() {
        client.fetchHashtagTimeline("java", PageCursor.of("123", "", 2)).toCompletableFuture().join();

        verify(request).addQueryParameter("limit", "40");
        verify(request).addQueryParameter("max_id", "123");
        verify(request, never()).addQueryParameter(eq("min_id"), anyString());
    }

    /**
     * A min-id cursor ("Previous") sends min_id and not max_id.
     *
     * @author Om Patel
     */
    @Test
    public void minIdCursorSendsMinId() {
        client.fetchHashtagTimeline("java", PageCursor.of("", "456", 3)).toCompletableFuture().join();

        verify(request).addQueryParameter("limit", "40");
        verify(request).addQueryParameter("min_id", "456");
        verify(request, never()).addQueryParameter(eq("max_id"), anyString());
    }
}

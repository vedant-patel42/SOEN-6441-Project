package services;

import models.Post;
import org.junit.Before;
import org.junit.Test;
import play.libs.Json;
import play.libs.ws.WSClient;
import play.libs.ws.WSRequest;
import play.libs.ws.WSResponse;

import java.net.ConnectException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the error handling in {@link MastodonClient} (section 5.2).
 *
 * <p>The live API is never called: {@link WSClient}/{@link WSRequest} are mocks
 * and the status and body are stubbed. Partitions of the response: a 2xx
 * success, an unauthorized (401) and forbidden (403) response, a server error
 * (&ge; 300), an informational status (&lt; 200), and a network failure. Each
 * test asserts the exact outcome — the mapped posts, or the exact exception
 * type the client reports.</p>
 *
 * @author Vatsal Raviya
 */
public class MastodonClientErrorTest {

    /** Mocked Play HTTP client. */
    private WSClient ws;

    /** Mocked request; every builder method returns the same mock. */
    private WSRequest request;

    /** Mocked response whose status/body each test stubs. */
    private WSResponse response;

    /** Client under test. */
    private MastodonClient client;

    /**
     * Wires the client to mocks.
     *
     * @author Vatsal Raviya
     */
    @Before
    public void setUp() {
        ws = mock(WSClient.class);
        request = mock(WSRequest.class, RETURNS_SELF);
        response = mock(WSResponse.class);
        MastodonConfig config = mock(MastodonConfig.class);
        when(config.getInstance()).thenReturn("https://mastodon.example");
        when(config.getAccessToken()).thenReturn("test-token");
        when(config.getPageSize()).thenReturn(40);
        when(config.getTimeOutMs()).thenReturn(5000);
        when(ws.url(anyString())).thenReturn(request);
        client = new MastodonRestClient(ws, config);
    }

    /**
     * Runs a fetch expected to fail and returns the underlying cause.
     *
     * @return the exception the client reported
     * @author Vatsal Raviya
     */
    private Throwable fetchFailure() {
        try {
            client.fetchHashtagTimeline("java").toCompletableFuture().join();
            fail("expected the fetch to fail");
            return null;
        } catch (CompletionException ex) {
            return ex.getCause();
        }
    }

    /**
     * A 2xx response is mapped to posts.
     *
     * @author Vatsal Raviya
     */
    @Test
    public void successStatusReturnsPosts() {
        when(request.get()).thenReturn(CompletableFuture.completedFuture(response));
        when(response.getStatus()).thenReturn(200);
        when(response.asJson()).thenReturn(Json.parse("[{\"id\":\"1\",\"content\":\"<p>hi</p>\"}]"));

        List<Post> posts = client.fetchHashtagTimeline("java").toCompletableFuture().join();

        assertEquals(1, posts.size());
        assertEquals("1", posts.get(0).getId());
    }

    /**
     * A 401 response becomes an authentication exception.
     *
     * @author Vatsal Raviya
     */
    @Test
    public void unauthorizedBecomesAuthException() {
        when(request.get()).thenReturn(CompletableFuture.completedFuture(response));
        when(response.getStatus()).thenReturn(401);

        assertTrue(fetchFailure() instanceof MastodonAuthException);
    }

    /**
     * A 403 response becomes an authentication exception.
     *
     * @author Vatsal Raviya
     */
    @Test
    public void forbiddenBecomesAuthException() {
        when(request.get()).thenReturn(CompletableFuture.completedFuture(response));
        when(response.getStatus()).thenReturn(403);

        assertTrue(fetchFailure() instanceof MastodonAuthException);
    }

    /**
     * A 500 response becomes a service exception.
     *
     * @author Vatsal Raviya
     */
    @Test
    public void serverErrorBecomesServiceException() {
        when(request.get()).thenReturn(CompletableFuture.completedFuture(response));
        when(response.getStatus()).thenReturn(500);

        assertTrue(fetchFailure() instanceof MastodonServiceException);
    }

    /**
     * An informational status (&lt; 200) becomes a service exception.
     *
     * @author Vatsal Raviya
     */
    @Test
    public void belowOkStatusBecomesServiceException() {
        when(request.get()).thenReturn(CompletableFuture.completedFuture(response));
        when(response.getStatus()).thenReturn(100);

        assertTrue(fetchFailure() instanceof MastodonServiceException);
    }

    /**
     * A network failure becomes a service exception.
     *
     * @author Vatsal Raviya
     */
    @Test
    public void networkFailureBecomesServiceException() {
        when(request.get()).thenReturn(CompletableFuture.failedFuture(new ConnectException("down")));

        assertTrue(fetchFailure() instanceof MastodonServiceException);
    }
}

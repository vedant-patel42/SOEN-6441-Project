package services;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionStage;
import javax.inject.Inject;
import javax.inject.Singleton;
import models.PageCursor;
import models.Post;
import play.libs.ws.WSClient;
import play.libs.ws.WSRequest;
import play.libs.ws.WSResponse;

/**
 * {@link MastodonClient} implementation backed by the Mastodon REST API.
 *
 * <p>Uses Play's {@link WSClient} to call
 * {@code GET /api/v1/timelines/tag/{hashtag}} directly. As section 4.2
 * requires, no Mastodon wrapper library is involved: the URL, the
 * {@code limit}, {@code max_id} and {@code min_id} parameters and the bearer
 * authorisation header are all built here.</p>
 *
 * <p>Mapping happens here, at the boundary, through {@link PostMapper}, so no
 * caller ever sees a {@code JsonNode}. That is what section 5.3 means by
 * keeping business logic out of the controller, and what section 8 means by
 * keeping the application's post representation independent of the REST
 * API.</p>
 *
 * <p>This class is also where HTTP failures become typed exceptions
 * (section 5.2), so that no component above it has to know what a status code
 * is. The whole call chain is built from {@code handle}; nothing here blocks
 * (section 5.5).</p>
 *
 * <p>The paging parameters are Om Patel's work from section 5.1 and the typed
 * failure handling is Vatsal Raviya's from section 5.2; both were moved here
 * unchanged when the client was split into an interface and an implementation
 * so that the caching service could be unit tested.</p>
 *
 * @author Om Patel
 * @author Vatsal Raviya
 * @author Vedant Patel
 */
@Singleton
public class MastodonRestClient implements MastodonClient {

    /** Path of the hashtag timeline endpoint, relative to the instance root. */
    private static final String TAG_TIMELINE_PATH = "/api/v1/timelines/tag/";

    /** Play's non-blocking HTTP client, supplied by Guice. */
    private final WSClient ws;

    /** Instance URL, credential, paging limit and timeout. */
    private final MastodonConfig mastodonConfig;

    /**
     * Creates the client.
     *
     * @param ws             Play's HTTP client
     * @param mastodonConfig the Mastodon configuration
     */
    @Inject
    public MastodonRestClient(WSClient ws, MastodonConfig mastodonConfig) {
        this.ws = ws;
        this.mastodonConfig = mastodonConfig;
    }

    /**
     * {@inheritDoc}
     *
     * <p>The hashtag is URL-encoded, because a tag may contain non-ASCII
     * letters and would otherwise produce an invalid request URL. At most one
     * of {@code max_id} and {@code min_id} is ever sent, which
     * {@link PageCursor} guarantees: Mastodon cannot page in both directions at
     * once.</p>
     */
    @Override
    public CompletionStage<List<Post>> fetchHashtagTimeline(String hashtag, PageCursor cursor) {
        String url = mastodonConfig.getInstance()
                + TAG_TIMELINE_PATH
                + URLEncoder.encode(hashtag, StandardCharsets.UTF_8);

        WSRequest request = ws.url(url)
                .addHeader("Authorization", "Bearer " + mastodonConfig.getAccessToken())
                .addHeader("Accept", "application/json")
                .addQueryParameter("limit", String.valueOf(mastodonConfig.getPageSize()))
                .setRequestTimeout(Duration.ofMillis(mastodonConfig.getTimeOutMs()));

        if (cursor.hasMaxId()) {
            request = request.addQueryParameter("max_id", cursor.getMaxId());
        }
        if (cursor.hasMinId()) {
            request = request.addQueryParameter("min_id", cursor.getMinId());
        }

        return request.get().handle(this::toPostsOrThrow);
    }

    /**
     * Converts a response into posts, or throws a typed exception describing the
     * failure.
     *
     * <p>A failure to reach Mastodon - timeout, DNS failure, connection refused
     * - arrives as a non-null {@code error}; HTTP error statuses are read from
     * the response. Distinguishing authentication failure from everything else
     * matters because only the former is something the operator can fix, and
     * section 5.2 asks for a message the user can act on.</p>
     *
     * @param response the HTTP response, or {@code null} when the call failed
     * @param error    the failure that stopped the call, or {@code null} on success
     * @return the mapped posts when the response is a 2xx success
     * @author Vatsal Raviya
     */
    private List<Post> toPostsOrThrow(WSResponse response, Throwable error) {
        if (error != null) {
            throw new MastodonServiceException("Could not reach Mastodon.", error);
        }
        int status = response.getStatus();
        if (status == 401 || status == 403) {
            throw new MastodonAuthException("Mastodon rejected the request (HTTP " + status + ").");
        }
        if (status < 200 || status >= 300) {
            throw new MastodonServiceException("Mastodon returned HTTP " + status + ".");
        }
        return PostMapper.toPosts(response.asJson());
    }
}

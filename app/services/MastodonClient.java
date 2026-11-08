package services;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.fasterxml.jackson.databind.JsonNode;
import models.PageCursor;
import models.Post;
import play.libs.ws.WSClient;
import play.libs.ws.WSRequest;
import play.libs.ws.WSResponse;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionStage;

@Singleton
public class MastodonClient {
    private static final String TAG_TIMELINE_PATH = "/api/v1/timelines/tag/";
    private final WSClient ws;
    private final MastodonConfig mastodonConfig;

    @Inject
    public MastodonClient(WSClient ws, MastodonConfig mastodonConfig){
        this.ws = ws;
        this.mastodonConfig = mastodonConfig;
    }

    /**
     * Fetches the first (newest) page of a hashtag timeline.
     *
     * <p>Kept so existing callers still compile; it is the same as
     * {@link #fetchHashtagTimeline(String, PageCursor)} with
     * {@link PageCursor#first()}.</p>
     *
     * @param hashtag hashtag without the leading '#'
     * @return the posts of the first page, newest first
     * @author Om Patel
     */
    public CompletionStage<List<Post>> fetchHashtagTimeline(String hashtag){
        return fetchHashtagTimeline(hashtag, PageCursor.first());
    }

    /**
     * Fetches one page of a hashtag timeline (sections 4.1 and 5.1).
     *
     * <p>Every request is capped by Mastodon's {@code limit} parameter. Further
     * pages are requested with Mastodon's own paging parameters instead of one
     * large download: {@code max_id} for older posts, {@code min_id} for newer
     * ones. The call is non-blocking.</p>
     *
     * @param hashtag hashtag without the leading '#'
     * @param cursor  which page to fetch
     * @return the posts of that page, newest first
     * @author Om Patel
     */
    public CompletionStage<List<Post>> fetchHashtagTimeline(String hashtag, PageCursor cursor){
        String url = mastodonConfig.getInstance() + TAG_TIMELINE_PATH + URLEncoder.encode(hashtag, StandardCharsets.UTF_8);

        WSRequest request = ws.url(url)
                .addHeader("Authorization","Bearer " + mastodonConfig.getAccessToken())
                .addHeader("Accept", "application/json")
                .addQueryParameter("limit",String.valueOf(mastodonConfig.getPageSize()))
                .setRequestTimeout(Duration.ofMillis(mastodonConfig.getTimeOutMs()));
        if (cursor.hasMaxId()) {
            request = request.addQueryParameter("max_id", cursor.getMaxId());
        }
        if (cursor.hasMinId()) {
            request = request.addQueryParameter("min_id", cursor.getMinId());
        }

        return request.get()
                .handle(this::toPostsOrThrow);
    }

    /**
     * Converts a response into posts, or throws a typed exception describing the
     * failure. A failure to reach Mastodon (timeout, network error) arrives as a
     * non-null {@code error}; HTTP error statuses are read from the response.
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

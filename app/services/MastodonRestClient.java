package services;

import javax.inject.Inject;
import javax.inject.Singleton;

import models.PageCursor;
import models.Post;
import play.libs.ws.WSClient;
import play.libs.ws.WSRequest;
import play.libs.ws.WSResponse;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

@Singleton
public class MastodonRestClient implements MastodonClient{
    private static final String TAG_TIMELINE_PATH = "/api/v1/timelines/tag/";

    private final WSClient ws;

    private final MastodonConfig config;

    /**
     * Creates the client.
     *
     * @param ws     Play's HTTP client
     * @param config the Mastodon configuration
     */
    @Inject
    public MastodonRestClient(WSClient ws, MastodonConfig config) {
        this.ws = ws;
        this.config = config;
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
        String url = config.getInstance()
                + TAG_TIMELINE_PATH
                + URLEncoder.encode(hashtag, StandardCharsets.UTF_8);

        WSRequest request = ws.url(url)
                .addHeader("Authorization", "Bearer " + config.getAccessToken())
                .addHeader("Accept", "application/json")
                .addQueryParameter("limit", String.valueOf(config.getPageSize()))
                .setRequestTimeout(Duration.ofMillis(config.getTimeOutMs()));

        if (cursor.hasMaxId()) {
            request = request.addQueryParameter("max_id", cursor.getMaxId());
        }
        if (cursor.hasMinId()) {
            request = request.addQueryParameter("min_id", cursor.getMinId());
        }

        return request.get()
                .thenApply(WSResponse::asJson)
                .thenApply(PostMapper::toPosts);
    }
}

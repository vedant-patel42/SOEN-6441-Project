package services;

import javax.inject.Inject;
import javax.inject.Singleton;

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

    /** {@inheritDoc} */
    @Override
    public CompletionStage<List<Post>> fetchHashtagTimeline(String hashtag) {
        return fetchHashtagTimeline(hashtag, Optional.empty());
    }

    /**
     * {@inheritDoc}
     *
     * <p>The hashtag is URL-encoded, because a tag may contain non-ASCII
     * letters and would otherwise produce an invalid request URL. The
     * {@code limit} parameter is always sent, capped at 40 by
     * {@link MastodonConfig}, so the application never asks for an unbounded
     * number of posts (section 4.1).</p>
     */
    @Override
    public CompletionStage<List<Post>> fetchHashtagTimeline(String hashtag,
                                                            Optional<String> maxId) {
        String url = config.getInstance()
                + TAG_TIMELINE_PATH
                + URLEncoder.encode(hashtag, StandardCharsets.UTF_8);

        WSRequest request = ws.url(url)
                .addHeader("Authorization", "Bearer " + config.getAccessToken())
                .addHeader("Accept", "application/json")
                .addQueryParameter("limit", String.valueOf(config.getPageSize()))
                .setRequestTimeout(Duration.ofMillis(config.getTimeoutMs()));

        if (maxId.isPresent() && !maxId.get().isBlank()) {
            request = request.addQueryParameter("max_id", maxId.get());
        }

        return request.get()
                .thenApply(WSResponse::asJson)
                .thenApply(PostMapper::toPosts);
    }
}

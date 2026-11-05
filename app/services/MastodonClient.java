package services;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.fasterxml.jackson.databind.JsonNode;
import models.Post;
import play.libs.ws.WSClient;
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

    public CompletionStage<List<Post>> fetchHashtagTimeline(String hashtag){
        String url = mastodonConfig.getInstance() + TAG_TIMELINE_PATH + URLEncoder.encode(hashtag, StandardCharsets.UTF_8);

        return ws.url(url)
                .addHeader("Authorization","Bearer " + mastodonConfig.getAccessToken())
                .addHeader("Accept", "application/json")
                .addQueryParameter("limit",String.valueOf(mastodonConfig.getPageSize()))
                .setRequestTimeout(Duration.ofMillis(mastodonConfig.getTimeOutMs()))
                .get()
                .thenApply(WSResponse::asJson)
                .thenApply(PostMapper::toPosts);
    }
}

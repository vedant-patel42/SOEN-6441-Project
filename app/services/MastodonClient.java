package services;

import com.google.inject.ImplementedBy;
import models.Post;
import javax.inject.Inject;
import javax.inject.Singleton;

import com.fasterxml.jackson.databind.JsonNode;
import models.PageCursor;
import models.Post;
import play.libs.ws.WSClient;
import play.libs.ws.WSRequest;
import play.libs.ws.WSResponse;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

/**
 * The application's boundary to Mastodon.
 *
 * @author Vedant Patel
 */

@ImplementedBy(MastodonRestClient.class)
public interface MastodonClient {
    /**
     * @param hashtag hashtag to search for, without the leading '#'
     * @return a stage completing with the posts Mastodon returned
     */
    default CompletionStage<List<Post>> fetchHashtagTimeline(String hashtag){
        return fetchHashtagTimeline(hashtag, PageCursor.first());
    }

    /**
     * Fetches one page of a hashtag timeline (sections 4.1 and 5.1).
     *
     * <p>Every request is capped by Mastodon's {@code limit} parameter. Further
     * pages are requested with Mastodon's own paging parameters instead of one
     * large download: {@code max_id} for older posts, {@code min_id} for newer
     * ones.</p>
     *
     * @param hashtag hashtag without the leading '#'
     * @param cursor  which page to fetch
     * @return the posts of that page, newest first
     */
    CompletionStage<List<Post>> fetchHashtagTimeline(String hashtag, PageCursor cursor);
}

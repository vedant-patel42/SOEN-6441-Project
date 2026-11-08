package services;

import com.google.inject.ImplementedBy;
import models.Post;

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
    CompletionStage<List<Post>> fetchHashtagTimeline(String hashtag);

    /**
     * @param hashtag hashtag to search for, without the leading '#'
     * @param maxId   pagination cursor; absent for the newest page
     * @return a stage completing with the posts Mastodon returned
     */
    CompletionStage<List<Post>> fetchHashtagTimeline(String hashtag, Optional<String> maxId);
}

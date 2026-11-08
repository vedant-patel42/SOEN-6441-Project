package services;

import com.google.inject.ImplementedBy;
import models.Post;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

/**
 * The application service the controller talks to.
 *
 * @author Vedant Patel
 */
@ImplementedBy(MastodonServiceImpl.class)
public interface MastodonService {
    /**
     * @param hashtag hashtag to search for, without the leading '#'
     * @param maxId   pagination cursor; absent for the newest page
     * @return a stage completing with the posts
     */
    CompletionStage<List<Post>> search(String hashtag, Optional<String> maxId);

    /**
     * @param hashtag hashtag to report on
     * @return posts in arrival order; empty when the hashtag was never searched
     */
    List<Post> cachedPostsFor(String hashtag);

    /**
     * @param hashtag hashtag the post was retrieved under; may be empty
     * @param id      Mastodon status id
     * @return the post, or {@link Optional#empty()} when it is not cached
     */
    Optional<Post> cachedPost(String hashtag, String id);
}

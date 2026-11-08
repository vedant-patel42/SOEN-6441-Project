package services;

import com.google.inject.ImplementedBy;
import models.Post;
import models.PageCursor;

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
     * Retrieves one page of posts for a hashtag, from cache when possible.
     *
     * @param hashtag hashtag to search for, without the leading '#'
     * @param cursor  which page to fetch; {@link PageCursor#first()} for the newest
     * @return a stage completing with the posts
     */
    CompletionStage<List<Post>> search(String hashtag, PageCursor cursor);

    /**
     * Returns every post retrieved so far for a hashtag, without calling the API.
     *
     * <p>This is what section 5.3 means by a cache that "stores the information
     * to execute the different individual tasks": the analysis pages read from
     * here rather than issuing requests of their own.</p>
     *
     * @param hashtag hashtag to report on
     * @return posts in arrival order; empty when the hashtag was never searched
     */
    List<Post> cachedPostsFor(String hashtag);

    /**
     * Finds a single cached post, for an item-details page.
     *
     * @param hashtag hashtag the post was retrieved under; may be empty
     * @param id      Mastodon status id
     * @return the post, or {@link Optional#empty()} when it is not cached
     */
    Optional<Post> cachedPost(String hashtag, String id);
}

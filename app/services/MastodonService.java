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
     * Fetches only the posts newer than a given status id, always reaching the
     * API.
     *
     * <p>Added for Delivery 2's live updates, and the reason it exists rather
     * than reusing {@link #search} is worth stating. {@code search} caches by
     * hashtag and cursor, which is exactly what section 5.3 of Delivery 1
     * asked for: ask twice, pay once. But a live feed needs the opposite. If
     * the user actor polled {@code search(tag, PageCursor.first())} every few
     * seconds it would be served the same cached page forever and no new post
     * would ever appear.</p>
     *
     * <p>So this method deliberately bypasses the page cache. It still writes
     * what it finds into the per-hashtag accumulation, so the HTTP pages and
     * the word-statistics page see live posts too. Delivery 1's requirement is
     * untouched for the request/response paths; de-duplication of what this
     * returns is the user actor's job, which Delivery 2 asks for in its own
     * right.</p>
     *
     * @param hashtag the hashtag to poll, already normalised
     * @param sinceId return only posts newer than this status id; when blank,
     *                behaves as a request for the newest page
     * @return the newer posts, newest first, or an empty list when there are
     *         none
     */
    CompletionStage<List<Post>> fetchNewerThan(String hashtag, String sinceId);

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

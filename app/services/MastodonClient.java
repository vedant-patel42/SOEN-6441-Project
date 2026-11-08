package services;

import com.google.inject.ImplementedBy;
import java.util.List;
import java.util.concurrent.CompletionStage;
import models.PageCursor;
import models.Post;

/**
 * The application's boundary to Mastodon.
 *
 * <p>Everything above this interface - the service, the controller, the
 * analysis components and the views - depends only on {@link Post} and
 * {@link PageCursor}, never on HTTP or JSON. Two consequences follow, both
 * required by the assignment:</p>
 * <ul>
 *   <li>unit tests inject a fake or a Mockito mock and therefore never call the
 *       live API, which section 5.6 forbids;</li>
 *   <li>Delivery 2 can add a streaming implementation beside the REST one
 *       without touching any caller, which is what section 8 asks for.</li>
 * </ul>
 *
 * <p>Failures are reported by completing the returned stage exceptionally with
 * one of {@link MastodonAuthException}, {@link MastodonServiceException} or
 * {@link MalformedPostException}. The implementation decides which; the
 * controller turns them into friendly pages with appropriate HTTP statuses
 * (section 5.2). Nothing between them has to inspect an HTTP status code.</p>
 *
 * <p>Both methods are asynchronous: they hand back a {@link CompletionStage} so
 * that no thread ever blocks waiting for Mastodon (section 5.5).</p>
 *
 * @author Vedant Patel
 */
@ImplementedBy(MastodonRestClient.class)
public interface MastodonClient {

    /**
     * Fetches the first (newest) page of a hashtag timeline.
     *
     * <p>A {@code default} method rather than one every implementation has to
     * repeat: it is exactly {@link #fetchHashtagTimeline(String, PageCursor)}
     * with {@link PageCursor#first()}.</p>
     *
     * @param hashtag hashtag without the leading '#'
     * @return the posts of the first page, newest first
     */
    default CompletionStage<List<Post>> fetchHashtagTimeline(String hashtag) {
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

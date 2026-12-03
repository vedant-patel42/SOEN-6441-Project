package services;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.inject.Singleton;
import models.PageCursor;
import models.Post;

/**
 * In-memory store of everything MAWA has retrieved, keyed by hashtag.
 *
 * <p>Section 5.3 forbids querying the API more than once for the same hashtag
 * and asks for a caching strategy that "stores the information to execute the
 * different individual tasks". This class implements that with two levels:</p>
 * <ul>
 *   <li><strong>per page</strong> - a page already fetched for a given
 *       (hashtag, {@code max_id}) pair is replayed from memory, so repeating a
 *       search or paging back and forth issues no further HTTP request;</li>
 *   <li><strong>per hashtag</strong> - every post ever seen for a hashtag is
 *       also accumulated in arrival order. The individual-part pages read from
 *       this accumulation, so word statistics, author analysis, the statistics
 *       panel and the readability overview all analyse everything retrieved so
 *       far rather than only the page on screen.</li>
 * </ul>
 *
 * <p>Posts are de-duplicated by status id. {@link Post#equals(Object)} already
 * compares by id alone, and a {@link LinkedHashMap} keyed by id both
 * de-duplicates and preserves arrival order. That matters in Delivery 2, when
 * the streaming API begins feeding this same cache and a post may arrive by two
 * routes.</p>
 *
 * <p><strong>Thread safety.</strong> Play serves requests concurrently and this
 * is a {@code @Singleton}, so the cache is shared across all of them. The outer
 * maps are {@link ConcurrentHashMap}; the inner {@link LinkedHashMap} is not
 * thread-safe, so every read and write of one is synchronized on this
 * instance.</p>
 *
 * <p><strong>Known limitation.</strong> Entries never expire and the cache is
 * unbounded, so a long session searching many hashtags grows without limit.
 * That is acceptable for a demo application and is recorded in the README under
 * assumptions and limitations (section 9.2).</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "thread-safe
 * two-level in-memory cache for a Play app: pages keyed by hashtag and max_id,
 * plus all posts accumulated per hashtag and de-duplicated by id". Reviewed by
 * the author.</p>
 *
 * @author Vedant Patel
 */
@Singleton
public class SearchCache {

    /** Pages already retrieved, keyed by {@link #pageKey(String, PageCursor)}. */
    private final Map<String, List<Post>> pages = new ConcurrentHashMap<>();

    /**
     * All posts seen per hashtag, insertion-ordered and de-duplicated by status
     * id. Access is guarded by {@code this}; see the class documentation.
     */
    private final Map<String, LinkedHashMap<String, Post>> postsByHashtag =
            new ConcurrentHashMap<>();

    /**
     * Builds the page-level cache key.
     *
     * <p>The key is the hashtag plus the two Mastodon paging ids, and
     * deliberately <strong>excludes the cursor's page number</strong>.
     * {@link PageCursor} carries a page number for labelling the page in the
     * interface, but never sends it to Mastodon, so two cursors differing only
     * in that number describe the identical API request. Including it in the
     * key would cache the same response twice and issue a second HTTP call for
     * a page already held, which is what section 5.3 forbids.</p>
     *
     * <p>{@link PageCursor#getMaxId()} and {@link PageCursor#getMinId()} return
     * the empty string when absent, and the cursor guarantees at most one of
     * them is set, so the key is unambiguous without further encoding.</p>
     *
     * @param hashtag hashtag being searched
     * @param cursor  which page was requested
     * @return a key identifying one Mastodon request
     */
    private String pageKey(String hashtag, PageCursor cursor) {
        return hashtag + "@max=" + cursor.getMaxId() + "&min=" + cursor.getMinId();
    }

    /**
     * Looks up a page that has already been retrieved.
     *
     * @param hashtag hashtag being searched
     * @param cursor  which page was requested
     * @return the cached page, or {@link Optional#empty()} on a cache miss
     */
    public Optional<List<Post>> getPage(String hashtag, PageCursor cursor) {
        return Optional.ofNullable(pages.get(pageKey(hashtag, cursor)));
    }

    /**
     * Stores a freshly retrieved page and merges its posts into the per-hashtag
     * accumulation used by the individual-part pages.
     *
     * @param hashtag hashtag the page was retrieved for
     * @param cursor  the cursor the page was retrieved with
     * @param posts   the retrieved page; {@code null} is treated as empty
     */
    public void putPage(String hashtag, PageCursor cursor, List<Post> posts) {
        List<Post> page = (posts == null)
                ? Collections.emptyList()
                : List.copyOf(posts);

        pages.put(pageKey(hashtag, cursor), page);
        putPosts(hashtag, page);
    }

    /**
     * Merges posts into the per-hashtag accumulation without storing a page.
     *
     * <p>Added for Delivery 2's live refreshes. Each refresh asks for posts
     * newer than a different status id, so caching it as a page would add one
     * permanent entry to {@link #pages} per new post that ever arrives, while
     * no request would ever be served from it &mdash; a page nobody can ask
     * for. The accumulation is the part that matters: it is what
     * {@code cachedPostsFor} reads, so the word-statistics page and the
     * analysis pages see live posts too.</p>
     *
     * @param hashtag hashtag the posts were retrieved for
     * @param posts   the retrieved posts; {@code null} is treated as empty
     */
    public void putPosts(String hashtag, List<Post> posts) {
        List<Post> batch = (posts == null)
                ? Collections.emptyList()
                : List.copyOf(posts);

        LinkedHashMap<String, Post> accumulated =
                postsByHashtag.computeIfAbsent(hashtag, key -> new LinkedHashMap<>());

        synchronized (this) {
            for (Post post : batch) {
                accumulated.putIfAbsent(post.getId(), post);
            }
        }
    }

    /**
     * Returns every post retrieved so far for a hashtag.
     *
     * @param hashtag hashtag to report on
     * @return an unmodifiable snapshot in arrival order; empty when the hashtag
     *         has never been searched
     */
    public List<Post> getAllPosts(String hashtag) {
        LinkedHashMap<String, Post> accumulated = postsByHashtag.get(hashtag);
        if (accumulated == null) {
            return Collections.emptyList();
        }
        synchronized (this) {
            return Collections.unmodifiableList(new ArrayList<>(accumulated.values()));
        }
    }

    /**
     * Finds a single cached post by its status id, within one hashtag.
     *
     * <p>This is what will let the readability details page render a post on a
     * new page without a second API request, as section 5.3 requires.</p>
     *
     * @param hashtag hashtag the post was retrieved under
     * @param id      Mastodon status id
     * @return the post, or {@link Optional#empty()} if it is not cached
     */
    public Optional<Post> findPost(String hashtag, String id) {
        if (id == null) {
            return Optional.empty();
        }
        LinkedHashMap<String, Post> accumulated = postsByHashtag.get(hashtag);
        if (accumulated == null) {
            return Optional.empty();
        }
        synchronized (this) {
            return Optional.ofNullable(accumulated.get(id));
        }
    }

    /**
     * Searches every cached hashtag for a post id.
     *
     * <p>Used when a details page is reached by a bookmarked or shared URL that
     * carries no hashtag parameter.</p>
     *
     * @param id Mastodon status id
     * @return the post, or {@link Optional#empty()} if it is not cached
     */
    public Optional<Post> findPostAnywhere(String id) {
        if (id == null) {
            return Optional.empty();
        }
        synchronized (this) {
            for (LinkedHashMap<String, Post> accumulated : postsByHashtag.values()) {
                Post post = accumulated.get(id);
                if (post != null) {
                    return Optional.of(post);
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Reports how many pages are currently cached.
     *
     * <p>Exists so that tests can assert the cache actually stored something,
     * rather than inferring it from the absence of a second HTTP call.</p>
     *
     * @return the number of cached pages across all hashtags
     */
    public int cachedPageCount() {
        return pages.size();
    }

    /** Discards everything cached, so that one test cannot affect another. */
    public void clear() {
        pages.clear();
        postsByHashtag.clear();
    }
}

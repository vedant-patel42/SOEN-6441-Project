package services;

import models.Post;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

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
public class SearchCache {

    private static final String FIRST_PAGE = "first";
    private final Map<String, List<Post>> pages = new ConcurrentHashMap<>();
    private final Map<String, LinkedHashMap<String, Post>> postsByHashtag =
            new ConcurrentHashMap<>();

    /**
     * @param hashtag hashtag being searched
     * @param maxId   pagination cursor, possibly absent
     * @return a key distinguishing the newest page from each older page
     */
    private String pageKey(String hashtag, Optional<String> maxId) {
        return hashtag + "@" + maxId.filter(id -> !id.isBlank()).orElse(FIRST_PAGE);
    }

    /**
     * @param hashtag hashtag being searched
     * @param maxId   pagination cursor, possibly absent
     * @return the cached page, or {@link Optional#empty()} on a cache miss
     */
    public Optional<List<Post>> getPage(String hashtag, Optional<String> maxId) {
        return Optional.ofNullable(pages.get(pageKey(hashtag, maxId)));
    }

    /**
     * @param hashtag hashtag the page was retrieved for
     * @param maxId   pagination cursor the page was retrieved with
     * @param posts   the retrieved page; {@code null} is treated as empty
     */
    public void putPage(String hashtag, Optional<String> maxId, List<Post> posts) {
        List<Post> page = (posts == null)
                ? Collections.emptyList()
                : List.copyOf(posts);

        pages.put(pageKey(hashtag, maxId), page);

        LinkedHashMap<String, Post> accumulated =
                postsByHashtag.computeIfAbsent(hashtag, key -> new LinkedHashMap<>());

        synchronized (this) {
            for (Post post : page) {
                accumulated.putIfAbsent(post.getId(), post);
            }
        }
    }

    /**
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
     * @return the number of cached pages across all hashtags
     */
    public int cachedPageCount() {
        return pages.size();
    }

    public void clear() {
        pages.clear();
        postsByHashtag.clear();
    }
}

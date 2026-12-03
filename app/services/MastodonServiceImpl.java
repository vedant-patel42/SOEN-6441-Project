package services;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import javax.inject.Inject;
import javax.inject.Singleton;
import models.PageCursor;
import models.Post;

/**
 * Default {@link MastodonService}: a cache in front of a {@link MastodonClient}.
 *
 * <p>This class has no knowledge of HTTP or JSON, so substituting the streaming
 * client for the REST one in Delivery 2 requires no change here (section 8).</p>
 *
 * <p>{@code @Singleton} matters. Without it Guice would construct a new
 * instance per injection; each would hold its own {@link SearchCache} reference
 * and, more importantly, a non-singleton cache would start empty on every
 * request. The feature would appear to work while caching nothing.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "Play Java
 * caching service returning a completed future on a cache hit and delegating to
 * a client on a miss". Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
@Singleton
public class MastodonServiceImpl implements MastodonService {

    /**
     * Logs cache hits and misses, so that the caching strategy required by
     * section 5.3 is observable at run time rather than only in the tests.
     */
    private static final org.slf4j.Logger logger =
            org.slf4j.LoggerFactory.getLogger(MastodonServiceImpl.class);

    /** The boundary to Mastodon. */
    private final MastodonClient client;

    /** Page and per-hashtag cache. */
    private final SearchCache cache;

    /**
     * Creates the service.
     *
     * @param client boundary to Mastodon; a fake is injected in tests
     * @param cache  the shared cache
     */
    @Inject
    public MastodonServiceImpl(MastodonClient client, SearchCache cache) {
        this.client = client;
        this.cache = cache;
    }

    /**
     * {@inheritDoc}
     *
     * <p>A cache hit is returned as an already-completed stage. Repeating a
     * search therefore issues no HTTP request at all (section 5.3) while the
     * controller still sees one uniform asynchronous result and needs no branch
     * of its own (section 5.5).</p>
     *
     * <p>The page is written to the cache inside {@code thenApply}, so it is
     * stored only once the request has actually succeeded. A failed request
     * caches nothing and will be retried on the next search.</p>
     */
    @Override
    public CompletionStage<List<Post>> search(String hashtag, PageCursor cursor) {
        Optional<List<Post>> cached = cache.getPage(hashtag, cursor);
        if (cached.isPresent()) {
            logger.info("Cache HIT  #{} (page {}) - {} posts, no API call",
                    hashtag, cursor.getPage(), cached.get().size());
            return CompletableFuture.completedFuture(cached.get());
        }

        logger.info("Cache MISS #{} (page {}) - calling Mastodon",
                hashtag, cursor.getPage());

        return client.fetchHashtagTimeline(hashtag, cursor)
                .thenApply(posts -> {
                    cache.putPage(hashtag, cursor, posts);
                    return posts;
                });
    }

    /**
     * {@inheritDoc}
     *
     * <p>Goes to the client every time: no cache lookup, because a live
     * refresh that was served from cache would never produce a new post. The
     * result is still written into the cache on success, which both
     * accumulates the posts for {@link #cachedPostsFor} and means the HTTP
     * pages benefit from what the live feed discovered.</p>
     */
    @Override
    public CompletionStage<List<Post>> fetchNewerThan(String hashtag, String sinceId) {
        PageCursor cursor = (sinceId == null || sinceId.isBlank())
                ? PageCursor.first()
                : PageCursor.of("", sinceId, 1);

        logger.debug("Live refresh #{} since id {} - calling Mastodon", hashtag, sinceId);

        return client.fetchHashtagTimeline(hashtag, cursor)
                .thenApply(posts -> {
                    cache.putPosts(hashtag, posts);
                    return posts;
                });
    }

    /** {@inheritDoc} */
    @Override
    public List<Post> cachedPostsFor(String hashtag) {
        if (hashtag == null) {
            return List.of();
        }
        return cache.getAllPosts(hashtag);
    }

    /**
     * {@inheritDoc}
     *
     * <p>When a hashtag is given, that hashtag's accumulation is searched
     * first; if the post is not there - or no hashtag was given, as happens on a
     * shared or bookmarked details URL - every cached hashtag is searched.</p>
     */
    @Override
    public Optional<Post> cachedPost(String hashtag, String id) {
        if (hashtag == null || hashtag.isBlank()) {
            return cache.findPostAnywhere(id);
        }
        Optional<Post> withinHashtag = cache.findPost(hashtag, id);
        if (withinHashtag.isPresent()) {
            return withinHashtag;
        }
        return cache.findPostAnywhere(id);
    }
}

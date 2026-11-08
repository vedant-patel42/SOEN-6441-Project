package services;

import models.Post;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Default {@link MastodonService}: a cache in front of a {@link MastodonClient}.
 * @author Vedant Patel
 */

@Singleton
public class MastodonServiceImpl implements MastodonService{

    private final MastodonClient client;
    private final SearchCache cache;

    /** Logs cache hits and misses, so the caching strategy is observable. */
    private static final org.slf4j.Logger logger =
            org.slf4j.LoggerFactory.getLogger(MastodonServiceImpl.class);

    /**
     * @param client boundary to Mastodon; a fake is injected in tests
     * @param cache  the shared cache
     */
    @Inject
    public MastodonServiceImpl(MastodonClient client, SearchCache cache) {
        this.client = client;
        this.cache = cache;
    }

    @Override
    public CompletionStage<List<Post>> search(String hashtag, Optional<String> maxId) {
        Optional<List<Post>> cached = cache.getPage(hashtag, maxId);
        if (cached.isPresent()) {
            logger.info("Cache HIT  #{} (cursor {}) - {} posts, no API call",
                    hashtag, maxId.orElse("newest"), cached.get().size());
            return CompletableFuture.completedFuture(cached.get());
        }

        logger.info("Cache MISS #{} (cursor {}) - calling Mastodon",
                hashtag, maxId.orElse("newest"));

        return client.fetchHashtagTimeline(hashtag, maxId)
                .thenApply(posts -> {
                    cache.putPage(hashtag, maxId, posts);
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

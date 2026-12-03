package services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionException;
import models.PageCursor;
import models.Post;
import org.junit.Before;
import org.junit.Test;

/**
 * Unit tests for {@link MastodonServiceImpl}.
 *
 * <p>These tests are the demonstration that section 5.3 is satisfied: the
 * headline requirement, "do not query the API multiple times with the same
 * hashtag", is asserted directly by counting calls on a fake client. No test
 * here touches the network, which section 5.6 requires.</p>
 *
 * <p>Partitioned by what the service decides: cache hit against cache miss,
 * same key against different key, a failed request, and the lookup paths used
 * by an item-details page.</p>
 *
 * <p>{@code join()} is used to read the completed stages. Section 5.6 permits
 * that inside a test, and only inside a test.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "JUnit tests
 * proving a caching service calls its client once for repeated identical
 * searches, using a hand-written fake". Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
public class MastodonServiceImplTest {

    /** Posts the fake client returns. */
    private List<Post> posts;

    /** The fake standing in for the real HTTP client. */
    private FakeMastodonClient client;

    /** The cache the service under test uses. */
    private SearchCache cache;

    /** The service under test. */
    private MastodonServiceImpl service;

    /** Rebuilds the whole graph before each test, so none shares cache state. */
    @Before
    public void setUp() {
        posts = Arrays.asList(postWith("3"), postWith("2"));
        client = new FakeMastodonClient(posts);
        cache = new SearchCache();
        service = new MastodonServiceImpl(client, cache);
    }

    /**
     * Builds a post with the given id.
     *
     * @param id Mastodon status id
     * @return a post carrying that id
     */
    private Post postWith(String id) {
        return new Post(id, "someone", "Someone", null, "en",
                "Java is fun.", "https://example.com/" + id, "public");
    }

    /** A first search is a cache miss and must reach the client exactly once. */
    @Test
    public void firstSearchCallsTheClientOnce() {
        List<Post> result = service.search("java", PageCursor.first()).toCompletableFuture().join();

        assertEquals(1, client.callCount());
        assertEquals(2, result.size());
        assertEquals("3", result.get(0).getId());
        assertEquals(Collections.singletonList("java"), client.requestedHashtags());
    }

    /**
     * The headline section 5.3 requirement: searching the same hashtag twice
     * must issue only one HTTP request, and the second must return the same
     * posts.
     */
    @Test
    public void repeatedSearchDoesNotCallTheClientAgain() {
        List<Post> first = service.search("java", PageCursor.first()).toCompletableFuture().join();
        List<Post> second = service.search("java", PageCursor.first()).toCompletableFuture().join();

        assertEquals(1, client.callCount());
        assertEquals(first.size(), second.size());
        assertEquals("3", second.get(0).getId());
        assertEquals("2", second.get(1).getId());
    }

    /** Partition: a different hashtag is a different key and must reach the client. */
    @Test
    public void differentHashtagCallsTheClientAgain() {
        service.search("java", PageCursor.first()).toCompletableFuture().join();
        service.search("python", PageCursor.first()).toCompletableFuture().join();

        assertEquals(2, client.callCount());
        assertEquals(Arrays.asList("java", "python"), client.requestedHashtags());
    }

    /** Partition: the same hashtag with a cursor is a different page. */
    @Test
    public void differentCursorCallsTheClientAgain() {
        service.search("java", PageCursor.first()).toCompletableFuture().join();
        service.search("java", PageCursor.of("2", "", 2)).toCompletableFuture().join();

        assertEquals(2, client.callCount());
        assertEquals(PageCursor.first(), client.requestedCursors().get(0));
        assertEquals("2", client.requestedCursors().get(1).getMaxId());
        assertEquals(2, client.requestedCursors().get(1).getPage());
    }

    /** The cursor must be passed through to the client unchanged. */
    @Test
    public void cursorIsForwardedToTheClient() {
        service.search("java", PageCursor.of("12345", "", 2)).toCompletableFuture().join();

        assertEquals("12345", client.requestedCursors().get(0).getMaxId());
        assertEquals("", client.requestedCursors().get(0).getMinId());
    }

    /**
     * A failed request must cache nothing, so that a later search retries
     * rather than replaying a failure for the rest of the session.
     */
    @Test
    public void failedRequestIsNotCached() {
        client.failWith(new IllegalStateException("Mastodon unavailable"));

        try {
            service.search("java", PageCursor.first()).toCompletableFuture().join();
        } catch (CompletionException expected) {
            assertEquals("Mastodon unavailable", expected.getCause().getMessage());
        }

        assertEquals(0, cache.cachedPageCount());
        assertEquals(0, service.cachedPostsFor("java").size());
    }

    /** After a search, the accumulated posts are available without a further call. */
    @Test
    public void cachedPostsAreAvailableWithoutAFurtherCall() {
        service.search("java", PageCursor.first()).toCompletableFuture().join();

        List<Post> all = service.cachedPostsFor("java");

        assertEquals(1, client.callCount());
        assertEquals(2, all.size());
        assertEquals("3", all.get(0).getId());
    }

    /** Partition: a hashtag never searched accumulates nothing. */
    @Test
    public void cachedPostsForUnknownHashtagIsEmpty() {
        assertEquals(0, service.cachedPostsFor("neverSearched").size());
    }

    /** Partition: a null hashtag must not throw. */
    @Test
    public void cachedPostsForNullHashtagIsEmpty() {
        assertEquals(0, service.cachedPostsFor(null).size());
    }

    /** Partition for cachedPost: the hashtag is given and holds the post. */
    @Test
    public void findsCachedPostByHashtagAndId() {
        service.search("java", PageCursor.first()).toCompletableFuture().join();

        Optional<Post> found = service.cachedPost("java", "2");

        assertTrue(found.isPresent());
        assertEquals("2", found.get().getId());
        assertEquals(1, client.callCount());
    }

    /**
     * Partition for cachedPost: no hashtag is given, as on a bookmarked details
     * URL, so every cached hashtag is searched.
     */
    @Test
    public void findsCachedPostWithoutAHashtag() {
        service.search("java", PageCursor.first()).toCompletableFuture().join();

        assertTrue(service.cachedPost("", "2").isPresent());
        assertTrue(service.cachedPost(null, "2").isPresent());
    }

    /**
     * Partition for cachedPost: a hashtag is given but does not hold the post,
     * so the search widens to the other hashtags.
     */
    @Test
    public void fallsBackToOtherHashtagsWhenNotFoundInTheGivenOne() {
        service.search("python", PageCursor.first()).toCompletableFuture().join();

        Optional<Post> found = service.cachedPost("java", "2");

        assertTrue(found.isPresent());
        assertEquals("2", found.get().getId());
    }

    /** Partition for cachedPost: the id is in no cached hashtag at all. */
    @Test
    public void cachedPostMissesForUnknownId() {
        service.search("java", PageCursor.first()).toCompletableFuture().join();

        assertTrue(service.cachedPost("java", "999").isEmpty());
    }

    /**
     * {@code fetchNewerThan} reaches the client even when the page is cached.
     *
     * <p>The opposite of the requirement {@code search} satisfies, and
     * deliberately so: a live feed served from the cache would never show a new
     * post. Two calls, two client calls.</p>
     */
    @Test
    public void fetchNewerThanAlwaysReachesTheClient() {
        service.search("java", PageCursor.first()).toCompletableFuture().join();
        assertEquals(1, client.callCount());

        service.fetchNewerThan("java", "").toCompletableFuture().join();
        service.fetchNewerThan("java", "3").toCompletableFuture().join();

        assertEquals(3, client.callCount());
    }

    /** A blank {@code sinceId} asks for the newest page. */
    @Test
    public void fetchNewerThanWithoutASinceIdAsksForTheFirstPage() {
        service.fetchNewerThan("java", "").toCompletableFuture().join();

        assertEquals(PageCursor.first(), client.requestedCursors().get(0));
    }

    /** Partition: a null {@code sinceId} behaves as a blank one. */
    @Test
    public void fetchNewerThanTreatsNullSinceIdAsBlank() {
        service.fetchNewerThan("java", null).toCompletableFuture().join();

        assertEquals(PageCursor.first(), client.requestedCursors().get(0));
    }

    /** A given {@code sinceId} becomes the cursor's minimum id. */
    @Test
    public void fetchNewerThanPassesTheSinceIdAsAMinimumId() {
        service.fetchNewerThan("java", "3").toCompletableFuture().join();

        assertEquals("3", client.requestedCursors().get(0).getMinId());
    }

    /**
     * What a live refresh finds is readable by the analysis pages, but adds no
     * page to the cache.
     */
    @Test
    public void fetchNewerThanAccumulatesWithoutCachingAPage() {
        service.fetchNewerThan("java", "1").toCompletableFuture().join();

        assertEquals(2, service.cachedPostsFor("java").size());
        assertEquals(0, cache.cachedPageCount());
    }
}

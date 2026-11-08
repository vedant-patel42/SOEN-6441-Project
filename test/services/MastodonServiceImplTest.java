package services;

import models.Post;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for {@link MastodonServiceImpl}.
 *
 * @author Vedant Patel
 */
public class MastodonServiceImplTest {

    private List<Post> posts;
    private FakeMastodonClient client;
    private SearchCache cache;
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
        List<Post> result = service.search("java", Optional.empty()).toCompletableFuture().join();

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
        List<Post> first = service.search("java", Optional.empty()).toCompletableFuture().join();
        List<Post> second = service.search("java", Optional.empty()).toCompletableFuture().join();

        assertEquals(1, client.callCount());
        assertEquals(first.size(), second.size());
        assertEquals("3", second.get(0).getId());
        assertEquals("2", second.get(1).getId());
    }

    /** Partition: a different hashtag is a different key and must reach the client. */
    @Test
    public void differentHashtagCallsTheClientAgain() {
        service.search("java", Optional.empty()).toCompletableFuture().join();
        service.search("python", Optional.empty()).toCompletableFuture().join();

        assertEquals(2, client.callCount());
        assertEquals(Arrays.asList("java", "python"), client.requestedHashtags());
    }

    /** Partition: the same hashtag with a cursor is a different page. */
    @Test
    public void differentCursorCallsTheClientAgain() {
        service.search("java", Optional.empty()).toCompletableFuture().join();
        service.search("java", Optional.of("2")).toCompletableFuture().join();

        assertEquals(2, client.callCount());
        assertEquals(Optional.empty(), client.requestedCursors().get(0));
        assertEquals(Optional.of("2"), client.requestedCursors().get(1));
    }

    /** The cursor must be passed through to the client unchanged. */
    @Test
    public void cursorIsForwardedToTheClient() {
        service.search("java", Optional.of("12345")).toCompletableFuture().join();

        assertEquals(Optional.of("12345"), client.requestedCursors().get(0));
    }

    /**
     * A failed request must cache nothing, so that a later search retries
     * rather than replaying a failure for the rest of the session.
     */
    @Test
    public void failedRequestIsNotCached() {
        client.failWith(new IllegalStateException("Mastodon unavailable"));

        try {
            service.search("java", Optional.empty()).toCompletableFuture().join();
        } catch (CompletionException expected) {
            assertEquals("Mastodon unavailable", expected.getCause().getMessage());
        }

        assertEquals(0, cache.cachedPageCount());
        assertEquals(0, service.cachedPostsFor("java").size());
    }

    /** After a search, the accumulated posts are available without a further call. */
    @Test
    public void cachedPostsAreAvailableWithoutAFurtherCall() {
        service.search("java", Optional.empty()).toCompletableFuture().join();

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
        service.search("java", Optional.empty()).toCompletableFuture().join();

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
        service.search("java", Optional.empty()).toCompletableFuture().join();

        assertTrue(service.cachedPost("", "2").isPresent());
        assertTrue(service.cachedPost(null, "2").isPresent());
    }

    /**
     * Partition for cachedPost: a hashtag is given but does not hold the post,
     * so the search widens to the other hashtags.
     */
    @Test
    public void fallsBackToOtherHashtagsWhenNotFoundInTheGivenOne() {
        service.search("python", Optional.empty()).toCompletableFuture().join();

        Optional<Post> found = service.cachedPost("java", "2");

        assertTrue(found.isPresent());
        assertEquals("2", found.get().getId());
    }

    /** Partition for cachedPost: the id is in no cached hashtag at all. */
    @Test
    public void cachedPostMissesForUnknownId() {
        service.search("java", Optional.empty()).toCompletableFuture().join();

        assertTrue(service.cachedPost("java", "999").isEmpty());
    }
}

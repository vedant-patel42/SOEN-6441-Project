package services;

import models.Post;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

/**
 * Unit tests for {@link SearchCache}.
 * @author Vedant Patel
 */
public class SearchCacheTest {
    private SearchCache cache;

    @Before
    public void setUp() {
        cache = new SearchCache();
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

    /** Partition: nothing cached yet, so a lookup must miss rather than throw. */
    @Test
    public void lookupMissesOnAnEmptyCache() {
        assertTrue(cache.getPage("java", Optional.empty()).isEmpty());
        assertEquals(0, cache.cachedPageCount());
    }

    /** A stored page is returned by a lookup with the same key. */
    @Test
    public void storedPageIsReturned() {
        cache.putPage("java", Optional.empty(), Arrays.asList(postWith("1"), postWith("2")));

        Optional<List<Post>> page = cache.getPage("java", Optional.empty());

        assertTrue(page.isPresent());
        assertEquals(2, page.get().size());
        assertEquals("1", page.get().get(0).getId());
        assertEquals("2", page.get().get(1).getId());
        assertEquals(1, cache.cachedPageCount());
    }

    /** Partition: a different hashtag is a different key and must miss. */
    @Test
    public void pageForOneHashtagDoesNotServeAnother() {
        cache.putPage("java", Optional.empty(), Collections.singletonList(postWith("1")));

        assertTrue(cache.getPage("python", Optional.empty()).isEmpty());
    }

    /** Partition: the same hashtag with a cursor is a distinct page. */
    @Test
    public void pageWithCursorIsSeparateFromNewestPage() {
        cache.putPage("java", Optional.empty(), Collections.singletonList(postWith("9")));
        cache.putPage("java", Optional.of("9"), Collections.singletonList(postWith("8")));

        assertEquals("9", cache.getPage("java", Optional.empty()).get().get(0).getId());
        assertEquals("8", cache.getPage("java", Optional.of("9")).get().get(0).getId());
        assertEquals(2, cache.cachedPageCount());
    }

    /**
     * Partition: a blank cursor is treated as no cursor.
     *
     */
    @Test
    public void blankCursorIsTreatedAsTheNewestPage() {
        cache.putPage("java", Optional.empty(), Collections.singletonList(postWith("1")));

        assertTrue(cache.getPage("java", Optional.of("")).isPresent());
        assertEquals(1, cache.cachedPageCount());
    }

    /** Partition: a null page is stored as empty rather than throwing. */
    @Test
    public void nullPageIsStoredAsEmpty() {
        cache.putPage("java", Optional.empty(), null);

        assertTrue(cache.getPage("java", Optional.empty()).isPresent());
        assertEquals(0, cache.getPage("java", Optional.empty()).get().size());
        assertEquals(0, cache.getAllPosts("java").size());
    }

    /** Partition: a hashtag never searched accumulates nothing, and does not throw. */
    @Test
    public void accumulationForUnknownHashtagIsEmpty() {
        assertEquals(0, cache.getAllPosts("neverSearched").size());
    }

    /** Posts from several pages accumulate into one list for the analysis pages. */
    @Test
    public void postsFromSeveralPagesAccumulate() {
        cache.putPage("java", Optional.empty(), Arrays.asList(postWith("3"), postWith("2")));
        cache.putPage("java", Optional.of("2"), Arrays.asList(postWith("1")));

        List<Post> all = cache.getAllPosts("java");

        assertEquals(3, all.size());
        assertEquals("3", all.get(0).getId());
        assertEquals("2", all.get(1).getId());
        assertEquals("1", all.get(2).getId());
    }

    @Test
    public void overlappingPagesAreDeduplicatedByStatusId() {
        cache.putPage("java", Optional.empty(), Arrays.asList(postWith("3"), postWith("2")));
        cache.putPage("java", Optional.of("x"), Arrays.asList(postWith("2"), postWith("1")));

        List<Post> all = cache.getAllPosts("java");

        assertEquals(3, all.size());
        assertEquals("3", all.get(0).getId());
        assertEquals("2", all.get(1).getId());
        assertEquals("1", all.get(2).getId());
    }

    /** Accumulations for different hashtags stay separate. */
    @Test
    public void accumulationsAreKeptPerHashtag() {
        cache.putPage("java", Optional.empty(), Collections.singletonList(postWith("1")));
        cache.putPage("python", Optional.empty(), Collections.singletonList(postWith("2")));

        assertEquals(1, cache.getAllPosts("java").size());
        assertEquals("1", cache.getAllPosts("java").get(0).getId());
        assertEquals(1, cache.getAllPosts("python").size());
        assertEquals("2", cache.getAllPosts("python").get(0).getId());
    }

    /** Partition for findPost: the id is present under that hashtag. */
    @Test
    public void findsCachedPostWithinHashtag() {
        cache.putPage("java", Optional.empty(), Arrays.asList(postWith("1"), postWith("2")));

        Optional<Post> found = cache.findPost("java", "2");

        assertTrue(found.isPresent());
        assertEquals("2", found.get().getId());
        assertEquals("Java is fun.", found.get().getContentText());
    }

    /** Partition for findPost: the hashtag is known but the id is not in it. */
    @Test
    public void findPostMissesForUnknownIdInKnownHashtag() {
        cache.putPage("java", Optional.empty(), Collections.singletonList(postWith("1")));

        assertTrue(cache.findPost("java", "999").isEmpty());
    }

    /** Partition for findPost: the hashtag itself was never searched. */
    @Test
    public void findPostMissesForUnknownHashtag() {
        assertTrue(cache.findPost("neverSearched", "1").isEmpty());
    }

    /** Partition for findPost: a null id must not throw. */
    @Test
    public void findPostMissesForNullId() {
        cache.putPage("java", Optional.empty(), Collections.singletonList(postWith("1")));

        assertTrue(cache.findPost("java", null).isEmpty());
    }

    /**
     * Partition for findPostAnywhere: the post exists under some other hashtag.
     */
    @Test
    public void findsPostAcrossHashtags() {
        cache.putPage("python", Optional.empty(), Collections.singletonList(postWith("7")));

        Optional<Post> found = cache.findPostAnywhere("7");

        assertTrue(found.isPresent());
        assertEquals("7", found.get().getId());
    }

    /** Partition for findPostAnywhere: the id is in no hashtag at all. */
    @Test
    public void findPostAnywhereMissesForUnknownId() {
        cache.putPage("java", Optional.empty(), Collections.singletonList(postWith("1")));

        assertTrue(cache.findPostAnywhere("999").isEmpty());
    }

    /** Partition for findPostAnywhere: a null id must not throw. */
    @Test
    public void findPostAnywhereMissesForNullId() {
        assertTrue(cache.findPostAnywhere(null).isEmpty());
    }

    /** Clearing must empty both levels of the cache. */
    @Test
    public void clearEmptiesBothLevels() {
        cache.putPage("java", Optional.empty(), Collections.singletonList(postWith("1")));

        cache.clear();

        assertTrue(cache.getPage("java", Optional.empty()).isEmpty());
        assertEquals(0, cache.getAllPosts("java").size());
        assertEquals(0, cache.cachedPageCount());
        assertFalse(cache.findPostAnywhere("1").isPresent());
    }
}

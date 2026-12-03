package services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import models.PageCursor;
import models.Post;
import org.junit.Before;
import org.junit.Test;

/**
 * Unit tests for {@link SearchCache}.
 *
 * <p>Partitioned by the decisions the class makes: whether a page key has a
 * cursor, whether a hashtag has been seen before, whether a post id is present,
 * and whether an id is {@code null}. Every assertion compares concrete values,
 * since section 5.6 counts an existence check as not written.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "JUnit tests
 * for a two-level post cache: page lookup by hashtag and cursor, accumulation
 * per hashtag, de-duplication by id". Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
public class SearchCacheTest {

    /** The cache under test, rebuilt before each test. */
    private SearchCache cache;

    /** Creates a fresh cache so no test can depend on another's state. */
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
        assertTrue(cache.getPage("java", PageCursor.first()).isEmpty());
        assertEquals(0, cache.cachedPageCount());
    }

    /** A stored page is returned by a lookup with the same key. */
    @Test
    public void storedPageIsReturned() {
        cache.putPage("java", PageCursor.first(), Arrays.asList(postWith("1"), postWith("2")));

        Optional<List<Post>> page = cache.getPage("java", PageCursor.first());

        assertTrue(page.isPresent());
        assertEquals(2, page.get().size());
        assertEquals("1", page.get().get(0).getId());
        assertEquals("2", page.get().get(1).getId());
        assertEquals(1, cache.cachedPageCount());
    }

    /** Partition: a different hashtag is a different key and must miss. */
    @Test
    public void pageForOneHashtagDoesNotServeAnother() {
        cache.putPage("java", PageCursor.first(), Collections.singletonList(postWith("1")));

        assertTrue(cache.getPage("python", PageCursor.first()).isEmpty());
    }

    /** Partition: the same hashtag with a cursor is a distinct page. */
    @Test
    public void pageWithCursorIsSeparateFromNewestPage() {
        cache.putPage("java", PageCursor.first(), Collections.singletonList(postWith("9")));
        cache.putPage("java", PageCursor.of("9", "", 2), Collections.singletonList(postWith("8")));

        assertEquals("9", cache.getPage("java", PageCursor.first()).get().get(0).getId());
        assertEquals("8", cache.getPage("java", PageCursor.of("9", "", 2)).get().get(0).getId());
        assertEquals(2, cache.cachedPageCount());
    }

    /**
     * Partition: two cursors that differ only in their page number.
     *
     * <p>{@link PageCursor} carries a page number for labelling the page in the
     * interface but never sends it to Mastodon, so these two cursors describe
     * the identical API request. The cache key must therefore ignore the page
     * number: if it did not, the same response would be stored twice and a
     * second HTTP call would be made for a page already held, which section 5.3
     * forbids.</p>
     */
    @Test
    public void pageNumberIsNotPartOfTheCacheKey() {
        cache.putPage("java", PageCursor.of("9", "", 2),
                Collections.singletonList(postWith("8")));

        Optional<List<Post>> samePageDifferentLabel =
                cache.getPage("java", PageCursor.of("9", "", 5));

        assertTrue(samePageDifferentLabel.isPresent());
        assertEquals("8", samePageDifferentLabel.get().get(0).getId());
        assertEquals(1, cache.cachedPageCount());
    }

    /**
     * Partition: a cursor paging towards newer posts is a distinct page.
     *
     * <p>A {@code min_id} request and a {@code max_id} request are different
     * Mastodon calls even for the same hashtag, so they must not share a cache
     * entry.</p>
     */
    @Test
    public void minIdCursorIsSeparateFromMaxIdCursor() {
        cache.putPage("java", PageCursor.of("9", "", 2),
                Collections.singletonList(postWith("8")));
        cache.putPage("java", PageCursor.of("", "5", 2),
                Collections.singletonList(postWith("6")));

        assertEquals("8", cache.getPage("java", PageCursor.of("9", "", 2)).get().get(0).getId());
        assertEquals("6", cache.getPage("java", PageCursor.of("", "5", 2)).get().get(0).getId());
        assertEquals(2, cache.cachedPageCount());
    }

    /** Partition: a null page is stored as empty rather than throwing. */
    @Test
    public void nullPageIsStoredAsEmpty() {
        cache.putPage("java", PageCursor.first(), null);

        assertTrue(cache.getPage("java", PageCursor.first()).isPresent());
        assertEquals(0, cache.getPage("java", PageCursor.first()).get().size());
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
        cache.putPage("java", PageCursor.first(), Arrays.asList(postWith("3"), postWith("2")));
        cache.putPage("java", PageCursor.of("2", "", 2), Arrays.asList(postWith("1")));

        List<Post> all = cache.getAllPosts("java");

        assertEquals(3, all.size());
        assertEquals("3", all.get(0).getId());
        assertEquals("2", all.get(1).getId());
        assertEquals("1", all.get(2).getId());
    }

    /**
     * Overlapping pages must not produce duplicate posts.
     *
     * <p>Two requests a moment apart commonly share statuses, and Delivery 2
     * will feed the same cache from the streaming API as well. The accumulation
     * is keyed by status id, so a post seen twice is stored once and keeps its
     * original position.</p>
     */
    @Test
    public void overlappingPagesAreDeduplicatedByStatusId() {
        cache.putPage("java", PageCursor.first(), Arrays.asList(postWith("3"), postWith("2")));
        cache.putPage("java", PageCursor.of("8", "", 2), Arrays.asList(postWith("2"), postWith("1")));

        List<Post> all = cache.getAllPosts("java");

        assertEquals(3, all.size());
        assertEquals("3", all.get(0).getId());
        assertEquals("2", all.get(1).getId());
        assertEquals("1", all.get(2).getId());
    }

    /** Accumulations for different hashtags stay separate. */
    @Test
    public void accumulationsAreKeptPerHashtag() {
        cache.putPage("java", PageCursor.first(), Collections.singletonList(postWith("1")));
        cache.putPage("python", PageCursor.first(), Collections.singletonList(postWith("2")));

        assertEquals(1, cache.getAllPosts("java").size());
        assertEquals("1", cache.getAllPosts("java").get(0).getId());
        assertEquals(1, cache.getAllPosts("python").size());
        assertEquals("2", cache.getAllPosts("python").get(0).getId());
    }

    /** Partition for findPost: the id is present under that hashtag. */
    @Test
    public void findsCachedPostWithinHashtag() {
        cache.putPage("java", PageCursor.first(), Arrays.asList(postWith("1"), postWith("2")));

        Optional<Post> found = cache.findPost("java", "2");

        assertTrue(found.isPresent());
        assertEquals("2", found.get().getId());
        assertEquals("Java is fun.", found.get().getContentText());
    }

    /** Partition for findPost: the hashtag is known but the id is not in it. */
    @Test
    public void findPostMissesForUnknownIdInKnownHashtag() {
        cache.putPage("java", PageCursor.first(), Collections.singletonList(postWith("1")));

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
        cache.putPage("java", PageCursor.first(), Collections.singletonList(postWith("1")));

        assertTrue(cache.findPost("java", null).isEmpty());
    }

    /**
     * Partition for findPostAnywhere: the post exists under some other hashtag.
     *
     * <p>This is the path a bookmarked details URL takes, where the hashtag is
     * not part of the link.</p>
     */
    @Test
    public void findsPostAcrossHashtags() {
        cache.putPage("python", PageCursor.first(), Collections.singletonList(postWith("7")));

        Optional<Post> found = cache.findPostAnywhere("7");

        assertTrue(found.isPresent());
        assertEquals("7", found.get().getId());
    }

    /** Partition for findPostAnywhere: the id is in no hashtag at all. */
    @Test
    public void findPostAnywhereMissesForUnknownId() {
        cache.putPage("java", PageCursor.first(), Collections.singletonList(postWith("1")));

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
        cache.putPage("java", PageCursor.first(), Collections.singletonList(postWith("1")));

        cache.clear();

        assertTrue(cache.getPage("java", PageCursor.first()).isEmpty());
        assertEquals(0, cache.getAllPosts("java").size());
        assertEquals(0, cache.cachedPageCount());
        assertFalse(cache.findPostAnywhere("1").isPresent());
    }

    /**
     * {@code putPosts} accumulates without adding a page.
     *
     * <p>This is the whole reason the method exists: Delivery 2's live
     * refreshes would otherwise add one permanent page entry per new post,
     * none of which any request could ever ask for.</p>
     */
    @Test
    public void putPostsAccumulatesWithoutStoringAPage() {
        cache.putPosts("java", Collections.singletonList(postWith("1")));

        assertEquals(1, cache.getAllPosts("java").size());
        assertEquals("1", cache.getAllPosts("java").get(0).getId());
        assertEquals(0, cache.cachedPageCount());
        assertTrue(cache.getPage("java", PageCursor.first()).isEmpty());
    }

    /** {@code putPosts} merges with what a page already contributed. */
    @Test
    public void putPostsMergesWithAnEarlierPage() {
        cache.putPage("java", PageCursor.first(), Collections.singletonList(postWith("1")));

        cache.putPosts("java", Arrays.asList(postWith("2"), postWith("1")));

        List<Post> all = cache.getAllPosts("java");
        assertEquals(2, all.size());
        assertEquals("1", all.get(0).getId());
        assertEquals("2", all.get(1).getId());
    }

    /** Partition: {@code putPosts} treats null as empty rather than throwing. */
    @Test
    public void putPostsTreatsNullAsEmpty() {
        cache.putPosts("java", null);

        assertEquals(0, cache.getAllPosts("java").size());
    }
}

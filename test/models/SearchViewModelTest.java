package models;

import org.junit.Test;
import services.analysis.ReadabilityScore;

import java.util.*;

import static org.junit.Assert.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for {@link SearchViewModel}.
 *
 * @author Vedant Patel
 */
public class SearchViewModelTest {
    /** Tolerance for comparing doubles. */
    private static final double DELTA = 0.0001;

    /**
     * Builds a post carrying the given id.
     *
     * @param id Mastodon status id
     * @return a post with that id and placeholder content
     */
    private Post postWith(String id) {
        return new Post(id, "someone", "Someone", null, "en", "Java is fun.", "url", "public");
    }

    /** A fully populated view model must expose exactly what it was given. */
    @Test
    public void storesEveryFieldItIsGiven() {
        Post post = postWith("42");
        ReadabilityScore overview = new ReadabilityScore(100, 10, 150, 62.5, 8.0);
        Map<String, ReadabilityScore> perPost = new HashMap<>();
        perPost.put("42", new ReadabilityScore(6, 1, 6, 116.145, -1.45));

        SearchViewModel vm = new SearchViewModel(
                "java", Collections.singletonList(post), overview, perPost);

        assertEquals("java", vm.getHashtag());
        assertEquals(1, vm.getPosts().size());
        assertEquals("42", vm.getPosts().get(0).getId());
        assertEquals(62.5, vm.getOverviewReadability().getReadingEase(), DELTA);
        assertEquals(116.145, vm.readabilityOf("42").getReadingEase(), DELTA);
    }

    /** Partition: a null hashtag becomes the empty string, never null. */
    @Test
    public void nullHashtagBecomesEmptyString() {
        SearchViewModel vm = new SearchViewModel(
                null, Collections.emptyList(), ReadabilityScore.EMPTY, Collections.emptyMap());

        assertEquals("", vm.getHashtag());
    }

    /** Partition: a null post list becomes an empty list, never null. */
    @Test
    public void nullPostsBecomeEmptyList() {
        SearchViewModel vm = new SearchViewModel(
                "java", null, ReadabilityScore.EMPTY, Collections.emptyMap());

        assertEquals(0, vm.getPosts().size());
        assertTrue(vm.isEmpty());
    }

    /** Partition: a null overview score falls back to the EMPTY constant. */
    @Test
    public void nullOverviewBecomesEmptyScore() {
        SearchViewModel vm = new SearchViewModel(
                "java", Collections.emptyList(), null, Collections.emptyMap());

        assertSame(ReadabilityScore.EMPTY, vm.getOverviewReadability());
        assertTrue(vm.getOverviewReadability().isEmpty());
    }

    /** Partition: a null per-post map becomes an empty map, never null. */
    @Test
    public void nullPerPostMapBecomesEmptyMap() {
        SearchViewModel vm = new SearchViewModel(
                "java", Collections.emptyList(), ReadabilityScore.EMPTY, null);

        assertTrue(vm.readabilityOf("anything").isEmpty());
    }

    /** Partition for isEmpty: posts present. */
    @Test
    public void isNotEmptyWhenPostsPresent() {
        SearchViewModel vm = new SearchViewModel(
                "java",
                Arrays.asList(postWith("1"), postWith("2")),
                ReadabilityScore.EMPTY,
                Collections.emptyMap());

        assertFalse(vm.isEmpty());
        assertEquals(2, vm.getPosts().size());
    }

    /** Partition for readabilityOf: an id that was scored. */
    @Test
    public void readabilityOfKnownIdReturnsThatScore() {
        Map<String, ReadabilityScore> perPost = new HashMap<>();
        perPost.put("7", new ReadabilityScore(10, 2, 14, 70.5, 5.5));

        SearchViewModel vm = new SearchViewModel(
                "java", Collections.emptyList(), ReadabilityScore.EMPTY, perPost);

        assertEquals(10, vm.readabilityOf("7").getWords());
        assertEquals(70.5, vm.readabilityOf("7").getReadingEase(), DELTA);
    }

    /**
     * Partition for readabilityOf: an id that was never scored. Must fall back
     * to EMPTY rather than returning null, because the template calls methods
     * on the result without a null check.
     */
    @Test
    public void readabilityOfUnknownIdReturnsEmptyScore() {
        Map<String, ReadabilityScore> perPost = new HashMap<>();
        perPost.put("7", new ReadabilityScore(10, 2, 14, 70.5, 5.5));

        SearchViewModel vm = new SearchViewModel(
                "java", Collections.emptyList(), ReadabilityScore.EMPTY, perPost);

        assertSame(ReadabilityScore.EMPTY, vm.readabilityOf("999"));
        assertTrue(vm.readabilityOf("999").isEmpty());
    }

    /**
     * The view model must be unaffected by later mutation of the collection
     * passed to its constructor, since the page would otherwise render data the
     * controller no longer intends.
     */
    @Test
    public void defensivelyCopiesThePostList() {
        List<Post> mutable = new java.util.ArrayList<>();
        mutable.add(postWith("1"));

        SearchViewModel vm = new SearchViewModel(
                "java", mutable, ReadabilityScore.EMPTY, Collections.emptyMap());

        mutable.add(postWith("2"));

        assertEquals(1, vm.getPosts().size());
    }

    /** The same defensive-copy guarantee must hold for the per-post score map. */
    @Test
    public void defensivelyCopiesThePerPostMap() {
        Map<String, ReadabilityScore> mutable = new HashMap<>();
        mutable.put("1", new ReadabilityScore(6, 1, 6, 116.145, -1.45));

        SearchViewModel vm = new SearchViewModel(
                "java", Collections.emptyList(), ReadabilityScore.EMPTY, mutable);

        mutable.put("2", new ReadabilityScore(9, 2, 12, 70.0, 5.0));

        assertTrue(vm.readabilityOf("2").isEmpty());
    }
}

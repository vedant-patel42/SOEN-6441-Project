package models;

import org.junit.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;

/**
 * Unit tests for {@link Pagination}.
 *
 * <p>Partitions: page 1, page 2 and page 3 or later; a full page (size equal to
 * or above the page size), a short page, an empty page and a null list. Each
 * test checks every link value exactly.</p>
 *
 * @author Om Patel
 */
public class PaginationTest {

    /** Page size used by most tests. */
    private static final int SIZE = 3;

    /**
     * Builds a post with the given id; the other fields do not matter here.
     *
     * @param id status id
     * @return a post with that id
     * @author Om Patel
     */
    private static Post post(String id) {
        return new Post(id, "acct", "Name", Instant.EPOCH, "en", "text", "", "public");
    }

    /**
     * Builds a list of posts, newest first, with the given ids.
     *
     * @param ids status ids, newest first
     * @return the posts
     * @author Om Patel
     */
    private static List<Post> posts(String... ids) {
        return Arrays.stream(ids).map(PaginationTest::post).collect(Collectors.toList());
    }

    /**
     * Asserts every value of a pagination in one call.
     *
     * @param p             the pagination to check
     * @param page          expected page
     * @param hasPrevious   expected previous flag
     * @param previousMinId expected previous min id
     * @param previousPage  expected previous page
     * @param hasNext       expected next flag
     * @param nextMaxId     expected next max id
     * @author Om Patel
     */
    private static void assertPager(Pagination p, int page, boolean hasPrevious, String previousMinId,
                                    int previousPage, boolean hasNext, String nextMaxId) {
        assertEquals(page, p.getPage());
        assertEquals(hasPrevious, p.hasPrevious());
        assertEquals(previousMinId, p.getPreviousMinId());
        assertEquals(previousPage, p.getPreviousPage());
        assertEquals(hasNext, p.hasNext());
        assertEquals(nextMaxId, p.getNextMaxId());
        assertEquals(page + 1, p.getNextPage());
    }

    /**
     * First page, full: no Previous, Next goes older than the last post.
     *
     * @author Om Patel
     */
    @Test
    public void firstPageFull() {
        Pagination p = Pagination.of(PageCursor.first(), posts("30", "20", "10"), SIZE);
        assertPager(p, 1, false, "", 1, true, "10");
    }

    /**
     * First page, short: no Previous and no Next, because Mastodon has nothing older.
     *
     * @author Om Patel
     */
    @Test
    public void firstPageShort() {
        Pagination p = Pagination.of(PageCursor.first(), posts("30", "20"), SIZE);
        assertPager(p, 1, false, "", 1, false, "");
    }

    /**
     * First page, empty: no links at all.
     *
     * @author Om Patel
     */
    @Test
    public void firstPageEmpty() {
        Pagination p = Pagination.of(PageCursor.first(), Collections.emptyList(), SIZE);
        assertPager(p, 1, false, "", 1, false, "");
    }

    /**
     * A null post list behaves like an empty one.
     *
     * @author Om Patel
     */
    @Test
    public void nullPostsAreEmpty() {
        Pagination p = Pagination.of(PageCursor.first(), null, SIZE);
        assertPager(p, 1, false, "", 1, false, "");
    }

    /**
     * Page 2, full: Previous goes straight back to the plain first page.
     *
     * @author Om Patel
     */
    @Test
    public void secondPagePreviousIsFirstPage() {
        Pagination p = Pagination.of(PageCursor.of("10", "", 2), posts("9", "8", "7"), SIZE);
        assertPager(p, 2, true, "", 1, true, "7");
    }

    /**
     * Page 3, full: Previous asks for posts newer than the first post here.
     *
     * @author Om Patel
     */
    @Test
    public void thirdPagePreviousUsesMinId() {
        Pagination p = Pagination.of(PageCursor.of("7", "", 3), posts("6", "5", "4"), SIZE);
        assertPager(p, 3, true, "6", 2, true, "4");
    }

    /**
     * Page 3, short: Previous still works, Next is off because this is the last page.
     *
     * @author Om Patel
     */
    @Test
    public void lastPageHasNoNext() {
        Pagination p = Pagination.of(PageCursor.of("7", "", 3), posts("6"), SIZE);
        assertPager(p, 3, true, "6", 2, false, "");
    }

    /**
     * Page 4, empty: there is no first post to page from, so Previous goes to page 1.
     *
     * @author Om Patel
     */
    @Test
    public void emptyLaterPagePreviousIsFirstPage() {
        Pagination p = Pagination.of(PageCursor.of("1", "", 4), Collections.emptyList(), SIZE);
        assertPager(p, 4, true, "", 1, false, "");
    }

    /**
     * More posts than the page size still counts as a full page.
     *
     * @author Om Patel
     */
    @Test
    public void morePostsThanPageSizeHasNext() {
        Pagination p = Pagination.of(PageCursor.first(), posts("4", "3", "2", "1"), SIZE);
        assertPager(p, 1, false, "", 1, true, "1");
    }

    /**
     * A page reached with min id (going back) pages the same way as any other.
     *
     * @author Om Patel
     */
    @Test
    public void pageReachedWithMinId() {
        Pagination p = Pagination.of(PageCursor.of("", "3", 3), posts("6", "5", "4"), SIZE);
        assertPager(p, 3, true, "6", 2, true, "4");
    }
}

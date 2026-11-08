package models;

import java.util.Collections;
import java.util.List;

/**
 * The "Previous / Page N / Next" links shown under the search results
 * (section 5.1).
 *
 * <p>It is worked out from the cursor that was requested and the posts that
 * came back, using Mastodon's id-based paging:</p>
 * <ul>
 *   <li><b>Next</b> asks for posts older than the last (oldest) post on this
 *       page ({@code max_id}). It is offered only when the page was full: a
 *       shorter page means Mastodon has no older posts for the hashtag.</li>
 *   <li><b>Previous</b> asks for the posts immediately newer than the first
 *       (newest) post on this page ({@code min_id}). From page 2, or from an
 *       empty page, it simply goes back to the first page.</li>
 * </ul>
 *
 * @author Om Patel
 */
public final class Pagination {

    /** Current one-based page number. */
    private final int page;

    /** Whether a "Previous" link is shown. */
    private final boolean hasPrevious;

    /** {@code minId} for the "Previous" link; empty means "first page". */
    private final String previousMinId;

    /** Page number the "Previous" link leads to. */
    private final int previousPage;

    /** Whether a "Next" link is shown. */
    private final boolean hasNext;

    /** {@code maxId} for the "Next" link; empty when there is no next page. */
    private final String nextMaxId;

    /**
     * Creates the links from values that {@link #of} has already worked out.
     *
     * @param page          current page number
     * @param hasPrevious   whether to show "Previous"
     * @param previousMinId min id for "Previous", possibly empty
     * @param previousPage  page number for "Previous"
     * @param hasNext       whether to show "Next"
     * @param nextMaxId     max id for "Next", possibly empty
     * @author Om Patel
     */
    private Pagination(int page, boolean hasPrevious, String previousMinId, int previousPage,
                       boolean hasNext, String nextMaxId) {
        this.page = page;
        this.hasPrevious = hasPrevious;
        this.previousMinId = previousMinId;
        this.previousPage = previousPage;
        this.hasNext = hasNext;
        this.nextMaxId = nextMaxId;
    }

    /**
     * Works out the page links for one page of results.
     *
     * @param cursor   the cursor the page was fetched with
     * @param posts    the posts Mastodon returned, newest first; null is treated as empty
     * @param pageSize how many posts were requested (Mastodon's {@code limit})
     * @return the links to show, never null
     * @author Om Patel
     */
    public static Pagination of(PageCursor cursor, List<Post> posts, int pageSize) {
        List<Post> list = (posts == null) ? Collections.emptyList() : posts;
        int page = cursor.getPage();

        boolean hasPrevious = !cursor.isFirstPage();
        boolean previousIsFirst = page <= 2 || list.isEmpty();
        String previousMinId = (hasPrevious && !previousIsFirst) ? list.get(0).getId() : "";
        int previousPage = previousMinId.isEmpty() ? 1 : page - 1;

        boolean hasNext = !list.isEmpty() && list.size() >= pageSize;
        String nextMaxId = hasNext ? list.get(list.size() - 1).getId() : "";

        return new Pagination(page, hasPrevious, previousMinId, previousPage, hasNext, nextMaxId);
    }

    /**
     * Returns the current page number.
     *
     * @return the page number, at least 1
     * @author Om Patel
     */
    public int getPage() {
        return page;
    }

    /**
     * Tells whether the "Previous" link is active.
     *
     * @return true when this is not the first page
     * @author Om Patel
     */
    public boolean hasPrevious() {
        return hasPrevious;
    }

    /**
     * Returns the {@code minId} the "Previous" link sends.
     *
     * @return the min id, or an empty string to go to the first page
     * @author Om Patel
     */
    public String getPreviousMinId() {
        return previousMinId;
    }

    /**
     * Returns the page number the "Previous" link leads to.
     *
     * @return the previous page number
     * @author Om Patel
     */
    public int getPreviousPage() {
        return previousPage;
    }

    /**
     * Tells whether the "Next" link is active.
     *
     * @return true when Mastodon may have older posts
     * @author Om Patel
     */
    public boolean hasNext() {
        return hasNext;
    }

    /**
     * Returns the {@code maxId} the "Next" link sends.
     *
     * @return the id of the oldest post on this page, or an empty string
     * @author Om Patel
     */
    public String getNextMaxId() {
        return nextMaxId;
    }

    /**
     * Returns the page number the "Next" link leads to.
     *
     * @return the current page number plus one
     * @author Om Patel
     */
    public int getNextPage() {
        return page + 1;
    }
}

package models;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Which page of a hashtag timeline to request from Mastodon (section 5.1).
 *
 * <p>Mastodon pages through a timeline with status ids rather than page
 * numbers:</p>
 * <ul>
 *   <li>{@code max_id} returns the posts <em>older</em> than the given id, which
 *       is how the "Next" link moves further back in time;</li>
 *   <li>{@code min_id} returns the posts <em>immediately newer</em> than the
 *       given id, which is how the "Previous" link moves back towards the
 *       newest posts.</li>
 * </ul>
 * <p>A cursor holds at most one of the two ids, plus the page number shown to
 * the user. Both ids come from the browser's query string, so anything that is
 * not a plain numeric Mastodon id is discarded and the first page is used
 * instead. The page number only labels the page; Mastodon never sees it.</p>
 *
 * <p>The class is immutable and independent of how posts are fetched, so the
 * same cursor works if the REST client is replaced in Delivery 2.</p>
 *
 * @author Om Patel
 */
public final class PageCursor {

    /** Mastodon status ids are decimal numbers (snowflake ids); 30 digits is a generous upper bound. */
    private static final Pattern STATUS_ID = Pattern.compile("\\d{1,30}");

    /** The cursor for the newest posts: no id, page 1. */
    private static final PageCursor FIRST = new PageCursor("", "", 1);

    /** Fetch posts older than this id, or an empty string for none. */
    private final String maxId;

    /** Fetch posts immediately newer than this id, or an empty string for none. */
    private final String minId;

    /** One-based page number shown to the user. */
    private final int page;

    /**
     * Creates a cursor from values that have already been validated.
     *
     * @param maxId cleaned max id, possibly empty
     * @param minId cleaned min id, possibly empty
     * @param page  page number, at least 1
     * @author Om Patel
     */
    private PageCursor(String maxId, String minId, int page) {
        this.maxId = maxId;
        this.minId = minId;
        this.page = page;
    }

    /**
     * Returns the cursor for the first (newest) page.
     *
     * @return the shared first-page cursor
     * @author Om Patel
     */
    public static PageCursor first() {
        return FIRST;
    }

    /**
     * Builds a cursor from raw query-string values.
     *
     * <p>Rules: an id that is null, blank or not numeric is ignored. If both ids
     * are valid, {@code maxId} wins, because Mastodon cannot page in both
     * directions at once. With no valid id the result is always the first page,
     * whatever {@code page} says. With an id the page is at least 2, because a
     * page reached through a cursor cannot be the first one.</p>
     *
     * @param maxId raw {@code maxId} query value, may be null
     * @param minId raw {@code minId} query value, may be null
     * @param page  raw page number
     * @return a valid cursor, never null
     * @author Om Patel
     */
    public static PageCursor of(String maxId, String minId, int page) {
        String max = clean(maxId);
        String min = max.isEmpty() ? clean(minId) : "";
        if (max.isEmpty() && min.isEmpty()) {
            return FIRST;
        }
        return new PageCursor(max, min, Math.max(2, page));
    }

    /**
     * Trims a raw id and keeps it only if it looks like a Mastodon status id.
     *
     * @param raw value from the query string, may be null
     * @return the trimmed id, or an empty string if it is not valid
     * @author Om Patel
     */
    private static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        return STATUS_ID.matcher(trimmed).matches() ? trimmed : "";
    }

    /**
     * Returns the id to send as Mastodon's {@code max_id}.
     *
     * @return the max id, or an empty string when there is none
     * @author Om Patel
     */
    public String getMaxId() {
        return maxId;
    }

    /**
     * Returns the id to send as Mastodon's {@code min_id}.
     *
     * @return the min id, or an empty string when there is none
     * @author Om Patel
     */
    public String getMinId() {
        return minId;
    }

    /**
     * Returns the one-based page number shown to the user.
     *
     * @return the page number, at least 1
     * @author Om Patel
     */
    public int getPage() {
        return page;
    }

    /**
     * Tells whether a {@code max_id} parameter must be sent.
     *
     * @return true if this cursor has a max id
     * @author Om Patel
     */
    public boolean hasMaxId() {
        return !maxId.isEmpty();
    }

    /**
     * Tells whether a {@code min_id} parameter must be sent.
     *
     * @return true if this cursor has a min id
     * @author Om Patel
     */
    public boolean hasMinId() {
        return !minId.isEmpty();
    }

    /**
     * Tells whether this is the first (newest) page.
     *
     * @return true for page 1
     * @author Om Patel
     */
    public boolean isFirstPage() {
        return page == 1;
    }

    /**
     * Two cursors are equal when they have the same ids and page number.
     *
     * @param o the object to compare with
     * @return true if {@code o} is an equal cursor
     * @author Om Patel
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof PageCursor)) {
            return false;
        }
        PageCursor that = (PageCursor) o;
        return page == that.page && maxId.equals(that.maxId) && minId.equals(that.minId);
    }

    /**
     * Hash code consistent with {@link #equals(Object)}.
     *
     * @return the hash code
     * @author Om Patel
     */
    @Override
    public int hashCode() {
        return Objects.hash(maxId, minId, page);
    }

    /**
     * Readable form, used in test failure messages.
     *
     * @return for example {@code PageCursor{page=2, maxId=123, minId=}}
     * @author Om Patel
     */
    @Override
    public String toString() {
        return "PageCursor{page=" + page + ", maxId=" + maxId + ", minId=" + minId + "}";
    }
}

package models;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for {@link PageCursor}.
 *
 * <p>Partitions of the raw query values: no id (null, empty, blank), a valid
 * max id, a valid min id, both ids, an invalid id (letters, negative sign,
 * over 30 digits), an id with surrounding spaces, and page numbers below 2,
 * equal to 2 and above 2. Each test checks the exact ids and page number.</p>
 *
 * @author Om Patel
 */
public class PageCursorTest {

    /**
     * Asserts every field of a cursor in one call.
     *
     * @param cursor the cursor to check
     * @param maxId  expected max id
     * @param minId  expected min id
     * @param page   expected page number
     * @author Om Patel
     */
    private static void assertCursor(PageCursor cursor, String maxId, String minId, int page) {
        assertEquals(maxId, cursor.getMaxId());
        assertEquals(minId, cursor.getMinId());
        assertEquals(page, cursor.getPage());
        assertEquals(!maxId.isEmpty(), cursor.hasMaxId());
        assertEquals(!minId.isEmpty(), cursor.hasMinId());
        assertEquals(page == 1, cursor.isFirstPage());
    }

    /**
     * The first-page cursor has no ids and page 1.
     *
     * @author Om Patel
     */
    @Test
    public void firstHasNoIdsAndPageOne() {
        assertCursor(PageCursor.first(), "", "", 1);
    }

    /**
     * Null ids give the shared first-page cursor.
     *
     * @author Om Patel
     */
    @Test
    public void nullIdsGiveFirstPage() {
        assertSame(PageCursor.first(), PageCursor.of(null, null, 1));
    }

    /**
     * Empty and blank ids give the first page, whatever page number is passed.
     *
     * @author Om Patel
     */
    @Test
    public void emptyIdsIgnorePageNumber() {
        assertSame(PageCursor.first(), PageCursor.of("", "   ", 7));
    }

    /**
     * A valid max id is kept and the page number is kept when above 2.
     *
     * @author Om Patel
     */
    @Test
    public void validMaxIdIsKept() {
        assertCursor(PageCursor.of("115000000000000001", "", 3), "115000000000000001", "", 3);
    }

    /**
     * A valid min id is kept when there is no max id.
     *
     * @author Om Patel
     */
    @Test
    public void validMinIdIsKept() {
        assertCursor(PageCursor.of(null, "42", 2), "", "42", 2);
    }

    /**
     * When both ids are valid, max id wins and min id is dropped.
     *
     * @author Om Patel
     */
    @Test
    public void maxIdWinsOverMinId() {
        assertCursor(PageCursor.of("100", "200", 4), "100", "", 4);
    }

    /**
     * An invalid max id is dropped, so a valid min id is used instead.
     *
     * @author Om Patel
     */
    @Test
    public void invalidMaxIdFallsBackToMinId() {
        assertCursor(PageCursor.of("abc", "200", 5), "", "200", 5);
    }

    /**
     * Non-numeric, negative and over-long ids are all rejected.
     *
     * @author Om Patel
     */
    @Test
    public void invalidIdsGiveFirstPage() {
        assertSame(PageCursor.first(), PageCursor.of("12a", "-5", 3));
        assertSame(PageCursor.first(), PageCursor.of("1234567890123456789012345678901", "", 3));
    }

    /**
     * Thirty digits is the longest id that is still accepted.
     *
     * @author Om Patel
     */
    @Test
    public void thirtyDigitIdIsAccepted() {
        String id = "123456789012345678901234567890";
        assertCursor(PageCursor.of(id, "", 2), id, "", 2);
    }

    /**
     * Spaces around an id are trimmed.
     *
     * @author Om Patel
     */
    @Test
    public void idIsTrimmed() {
        assertCursor(PageCursor.of("  77 ", "", 2), "77", "", 2);
    }

    /**
     * With an id, a page number below 2 (including 0 and negative) becomes 2.
     *
     * @author Om Patel
     */
    @Test
    public void pageBelowTwoWithIdBecomesTwo() {
        assertCursor(PageCursor.of("9", "", 1), "9", "", 2);
        assertCursor(PageCursor.of("9", "", 0), "9", "", 2);
        assertCursor(PageCursor.of("", "9", -3), "", "9", 2);
    }

    /**
     * Equal fields mean equal cursors and equal hash codes; the same instance is equal to itself.
     *
     * @author Om Patel
     */
    @Test
    public void equalCursorsAreEqual() {
        PageCursor a = PageCursor.of("10", "", 3);
        assertEquals(a, a);
        assertEquals(PageCursor.of("10", "", 3), a);
        assertEquals(PageCursor.of("10", "", 3).hashCode(), a.hashCode());
    }

    /**
     * Cursors differing in page, max id or min id are not equal, nor are null and other types.
     *
     * @author Om Patel
     */
    @Test
    public void differentCursorsAreNotEqual() {
        PageCursor a = PageCursor.of("10", "", 3);
        assertNotEquals(PageCursor.of("10", "", 4), a);
        assertNotEquals(PageCursor.of("11", "", 3), a);
        assertNotEquals(PageCursor.of("", "10", 3), PageCursor.of("", "11", 3));
        assertFalse(a.equals(null));
        assertFalse(a.equals("10"));
    }

    /**
     * toString shows the page and both ids.
     *
     * @author Om Patel
     */
    @Test
    public void toStringShowsFields() {
        assertEquals("PageCursor{page=2, maxId=5, minId=}", PageCursor.of("5", "", 2).toString());
        assertTrue(PageCursor.first().toString().startsWith("PageCursor{page=1"));
    }
}

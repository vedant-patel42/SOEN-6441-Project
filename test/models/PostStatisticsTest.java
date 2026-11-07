package models;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;

/**
 * Tests for {@link PostStatistics}, partitioned by zero and non-zero totals,
 * percentage rounding, and each branch of {@code equals}.
 *
 * @author Om Patel
 */
public class PostStatisticsTest {

    /**
     * Every getter returns exactly the value given to the constructor.
     *
     * @author Om Patel
     */
    @Test
    public void gettersReturnConstructorValues() {
        PostStatistics stats = new PostStatistics(10, 3, 2, 5, 1);
        assertEquals(10, stats.getTotal());
        assertEquals(3, stats.getPositiveCount());
        assertEquals(2, stats.getNegativeCount());
        assertEquals(5, stats.getNeutralCount());
        assertEquals(1, stats.getFailedCount());
    }

    /**
     * The empty summary has every count at zero and is a shared instance.
     *
     * @author Om Patel
     */
    @Test
    public void emptyHasAllZeroCounts() {
        PostStatistics empty = PostStatistics.empty();
        assertEquals(new PostStatistics(0, 0, 0, 0, 0), empty);
        assertSame(empty, PostStatistics.empty());
    }

    /**
     * Percentages are computed from the total when they divide evenly.
     *
     * @author Om Patel
     */
    @Test
    public void percentagesForEvenSplit() {
        PostStatistics stats = new PostStatistics(4, 2, 1, 1, 0);
        assertEquals(50, stats.getPositivePercent());
        assertEquals(25, stats.getNegativePercent());
        assertEquals(25, stats.getNeutralPercent());
    }

    /**
     * Percentages are rounded to the nearest whole number.
     *
     * @author Om Patel
     */
    @Test
    public void percentagesAreRounded() {
        PostStatistics stats = new PostStatistics(3, 1, 0, 2, 0);
        assertEquals(33, stats.getPositivePercent());
        assertEquals(0, stats.getNegativePercent());
        assertEquals(67, stats.getNeutralPercent());
    }

    /**
     * With a total of zero every percentage is zero instead of dividing by zero.
     *
     * @author Om Patel
     */
    @Test
    public void percentagesAreZeroWhenTotalIsZero() {
        PostStatistics stats = PostStatistics.empty();
        assertEquals(0, stats.getPositivePercent());
        assertEquals(0, stats.getNegativePercent());
        assertEquals(0, stats.getNeutralPercent());
    }

    /**
     * A summary is equal to itself.
     *
     * @author Om Patel
     */
    @Test
    public void equalsSameInstance() {
        PostStatistics stats = new PostStatistics(1, 1, 0, 0, 0);
        assertEquals(stats, stats);
    }

    /**
     * Two summaries with the same counts are equal.
     *
     * @author Om Patel
     */
    @Test
    public void equalsSameCounts() {
        assertEquals(new PostStatistics(5, 1, 2, 2, 1), new PostStatistics(5, 1, 2, 2, 1));
    }

    /**
     * A summary is not equal to {@code null} or to an object of another type.
     *
     * @author Om Patel
     */
    @Test
    public void notEqualToNullOrOtherType() {
        PostStatistics stats = new PostStatistics(1, 1, 0, 0, 0);
        assertNotEquals(stats, null);
        assertNotEquals(stats, "PostStatistics");
    }

    /**
     * Changing any single count makes two summaries unequal.
     *
     * @author Om Patel
     */
    @Test
    public void notEqualWhenAnyCountDiffers() {
        PostStatistics base = new PostStatistics(5, 1, 2, 2, 1);
        assertNotEquals(base, new PostStatistics(6, 1, 2, 2, 1));
        assertNotEquals(base, new PostStatistics(5, 0, 2, 2, 1));
        assertNotEquals(base, new PostStatistics(5, 1, 3, 2, 1));
        assertNotEquals(base, new PostStatistics(5, 1, 2, 3, 1));
        assertNotEquals(base, new PostStatistics(5, 1, 2, 2, 0));
    }

    /**
     * Equal summaries have equal hash codes.
     *
     * @author Om Patel
     */
    @Test
    public void hashCodeConsistentWithEquals() {
        assertEquals(new PostStatistics(5, 1, 2, 2, 1).hashCode(),
                new PostStatistics(5, 1, 2, 2, 1).hashCode());
    }

    /**
     * The text form lists every count.
     *
     * @author Om Patel
     */
    @Test
    public void toStringListsAllCounts() {
        assertEquals("PostStatistics{total=5, positive=1, negative=2, neutral=2, failed=1}",
                new PostStatistics(5, 1, 2, 2, 1).toString());
    }
}

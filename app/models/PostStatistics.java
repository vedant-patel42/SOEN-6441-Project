package models;

import java.util.Objects;

/**
 * Immutable summary of the posts retrieved for one search (task 4.3 c).
 *
 * <p>Holds the total number of posts and how many of them are positive,
 * negative and neutral. It also records how many posts could not be
 * classified; those posts are already included in the neutral count.</p>
 *
 * @author Om Patel
 */
public final class PostStatistics {
    private static final PostStatistics EMPTY = new PostStatistics(0, 0, 0, 0, 0);

    private final long total;
    private final long positiveCount;
    private final long negativeCount;
    private final long neutralCount;
    private final long failedCount;

    /**
     * Creates a statistics summary.
     *
     * @param total         the total number of posts retrieved
     * @param positiveCount the number of positive posts
     * @param negativeCount the number of negative posts
     * @param neutralCount  the number of neutral posts, including failed ones
     * @param failedCount   the number of posts whose sentiment could not be determined
     * @author Om Patel
     */
    public PostStatistics(long total, long positiveCount, long negativeCount,
                          long neutralCount, long failedCount) {
        this.total = total;
        this.positiveCount = positiveCount;
        this.negativeCount = negativeCount;
        this.neutralCount = neutralCount;
        this.failedCount = failedCount;
    }

    /**
     * Returns the statistics for a search that retrieved no posts.
     *
     * @return a summary where every count is zero
     * @author Om Patel
     */
    public static PostStatistics empty() {
        return EMPTY;
    }

    /**
     * Returns the total number of posts retrieved.
     *
     * @return the total number of posts
     * @author Om Patel
     */
    public long getTotal() {
        return total;
    }

    /**
     * Returns the number of positive posts.
     *
     * @return the positive post count
     * @author Om Patel
     */
    public long getPositiveCount() {
        return positiveCount;
    }

    /**
     * Returns the number of negative posts.
     *
     * @return the negative post count
     * @author Om Patel
     */
    public long getNegativeCount() {
        return negativeCount;
    }

    /**
     * Returns the number of neutral posts, including posts that failed analysis.
     *
     * @return the neutral post count
     * @author Om Patel
     */
    public long getNeutralCount() {
        return neutralCount;
    }

    /**
     * Returns the number of posts whose sentiment could not be determined.
     *
     * @return the failed post count
     * @author Om Patel
     */
    public long getFailedCount() {
        return failedCount;
    }

    /**
     * Returns the share of positive posts.
     *
     * @return the percentage of positive posts, rounded to a whole number
     * @author Om Patel
     */
    public long getPositivePercent() {
        return percentOf(positiveCount);
    }

    /**
     * Returns the share of negative posts.
     *
     * @return the percentage of negative posts, rounded to a whole number
     * @author Om Patel
     */
    public long getNegativePercent() {
        return percentOf(negativeCount);
    }

    /**
     * Returns the share of neutral posts.
     *
     * @return the percentage of neutral posts, rounded to a whole number
     * @author Om Patel
     */
    public long getNeutralPercent() {
        return percentOf(neutralCount);
    }

    /**
     * Converts a count into a whole-number percentage of the total.
     *
     * @param count the count to convert
     * @return the rounded percentage, or 0 when the total is 0
     * @author Om Patel
     */
    private long percentOf(long count) {
        if (total == 0) {
            return 0;
        }
        return Math.round(count * 100.0 / total);
    }

    /**
     * Two summaries are equal when all their counts are equal.
     *
     * @param other the object to compare with
     * @return {@code true} if {@code other} has the same counts
     * @author Om Patel
     */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof PostStatistics)) {
            return false;
        }
        PostStatistics that = (PostStatistics) other;
        return total == that.total
                && positiveCount == that.positiveCount
                && negativeCount == that.negativeCount
                && neutralCount == that.neutralCount
                && failedCount == that.failedCount;
    }

    /**
     * Returns a hash code consistent with {@link #equals(Object)}.
     *
     * @return the hash code of the counts
     * @author Om Patel
     */
    @Override
    public int hashCode() {
        return Objects.hash(total, positiveCount, negativeCount, neutralCount, failedCount);
    }

    /**
     * Returns a short description, used in logs and test failures.
     *
     * @return the counts as text
     * @author Om Patel
     */
    @Override
    public String toString() {
        return "PostStatistics{total=" + total
                + ", positive=" + positiveCount
                + ", negative=" + negativeCount
                + ", neutral=" + neutralCount
                + ", failed=" + failedCount + "}";
    }
}

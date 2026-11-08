package models;

import java.util.Objects;

/**
 * Immutable summary of how many posts one author contributed to a hashtag search.
 * Used by the Top Authors page (individual task d, Author Analysis).
 *
 * <p>GenAI disclosure: this class was drafted with Claude (Anthropic) using the prompt
 * "write the Author Analysis model class for the MAWA Play project", then reviewed and
 * adapted by the author.</p>
 *
 * @author Jeyasurya Chandrasekaran
 */
public final class AuthorStat {

    /** Unique Mastodon account name, e.g. "alice" or "bob@fosstodon.org". */
    private final String acct;

    /** Name shown to users. */
    private final String displayName;

    /** Number of posts written by this author. */
    private final long postCount;

    /**
     * Creates an author statistic.
     *
     * @param acct        unique Mastodon account name
     * @param displayName name shown to users
     * @param postCount   number of posts by this author
     * @author Jeyasurya Chandrasekaran
     */
    public AuthorStat(String acct, String displayName, long postCount) {
        this.acct = acct;
        this.displayName = displayName;
        this.postCount = postCount;
    }

    /**
     * Returns the unique account name.
     *
     * @return the account name
     * @author Jeyasurya Chandrasekaran
     */
    public String getAcct() {
        return acct;
    }

    /**
     * Returns the name shown to users.
     *
     * @return the display name
     * @author Jeyasurya Chandrasekaran
     */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * Returns the number of posts written by this author.
     *
     * @return the post count
     * @author Jeyasurya Chandrasekaran
     */
    public long getPostCount() {
        return postCount;
    }

    /**
     * Two statistics are equal when account, display name and count are all equal.
     *
     * @param o the object to compare with
     * @return true if {@code o} is an equal AuthorStat
     * @author Jeyasurya Chandrasekaran
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AuthorStat)) {
            return false;
        }
        AuthorStat other = (AuthorStat) o;
        return postCount == other.postCount
                && Objects.equals(acct, other.acct)
                && Objects.equals(displayName, other.displayName);
    }

    /**
     * Hash code consistent with {@link #equals(Object)}.
     *
     * @return hash of all fields
     * @author Jeyasurya Chandrasekaran
     */
    @Override
    public int hashCode() {
        return Objects.hash(acct, displayName, postCount);
    }

    /**
     * Readable form, printed by JUnit when a comparison fails.
     *
     * @return text such as {@code AuthorStat{alice, Alice, 3}}
     * @author Jeyasurya Chandrasekaran
     */
    @Override
    public String toString() {
        return "AuthorStat{" + acct + ", " + displayName + ", " + postCount + "}";
    }
}

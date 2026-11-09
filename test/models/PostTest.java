package models;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import org.junit.Test;

/**
 * Unit tests for {@link Post}.
 *
 * <p>Designed by partitioning each argument the constructor normalises -
 * present, {@code null}, and blank where blankness is treated differently from
 * {@code null} - plus the two branches of
 * {@link Post#getCreatedAtDisplay()} and the four branches of
 * {@link Post#equals(Object)}.</p>
 *
 * <p>The blank cases are separate tests rather than variations of the null
 * ones because the constructor uses {@code ||} for the display name and the
 * language, and Java short-circuits it: a {@code null} argument never
 * evaluates {@code isBlank()}, so a blank argument is the only way to reach
 * that half of the condition.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "JUnit tests
 * for an immutable domain object with a null-normalising constructor and
 * identity-by-key equals". Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
public class PostTest {

    /** A timestamp that is not the epoch, for the display and getter tests. */
    private static final Instant PUBLISHED = Instant.parse("2026-11-03T02:45:03.342Z");

    /**
     * Builds a fully populated post.
     *
     * @return a post with every field present
     */
    private static Post complete() {
        return new Post("117550212929159759", "nearskill", "Nearskill", PUBLISHED,
                "en", "Java is fun.", "https://mastodon.social/@nearskill/1", "public");
    }

    /** A fully populated post exposes every value unchanged. */
    @Test
    public void storesEveryFieldItIsGiven() {
        Post post = complete();

        assertEquals("117550212929159759", post.getId());
        assertEquals("nearskill", post.getAuthorAcct());
        assertEquals("Nearskill", post.getAuthorDisplayName());
        assertEquals(PUBLISHED, post.getCreatedAt());
        assertEquals("en", post.getLanguage());
        assertEquals("Java is fun.", post.getContentText());
        assertEquals("https://mastodon.social/@nearskill/1", post.getUrl());
        assertEquals("public", post.getVisibility());
    }

    /**
     * Partition: a null id is a programming error rather than something to
     * default, because the id is the cache key and the pagination cursor.
     */
    @Test
    public void nullIdIsRejected() {
        NullPointerException thrown = assertThrows(NullPointerException.class,
                () -> new Post(null, "a", "A", PUBLISHED, "en", "t", "u", "public"));

        assertEquals("id must not be null", thrown.getMessage());
    }

    /** Partition: a null account handle becomes the empty string. */
    @Test
    public void nullAuthorAcctBecomesEmptyString() {
        Post post = new Post("1", null, "A", PUBLISHED, "en", "t", "u", "public");

        assertEquals("", post.getAuthorAcct());
    }

    /**
     * Partition: a null display name falls back to the account handle, which is
     * more useful on screen than a blank.
     */
    @Test
    public void nullDisplayNameFallsBackToTheHandle() {
        Post post = new Post("1", "nearskill", null, PUBLISHED, "en", "t", "u", "public");

        assertEquals("nearskill", post.getAuthorDisplayName());
    }

    /**
     * Partition: a blank display name, which is the second operand of the
     * {@code ||} and is unreachable from the null case.
     */
    @Test
    public void blankDisplayNameFallsBackToTheHandle() {
        Post post = new Post("1", "nearskill", "   ", PUBLISHED, "en", "t", "u", "public");

        assertEquals("nearskill", post.getAuthorDisplayName());
    }

    /**
     * Partition: both the handle and the display name absent. The fallback
     * yields the empty string rather than null.
     */
    @Test
    public void absentHandleAndDisplayNameBothBecomeEmpty() {
        Post post = new Post("1", null, null, PUBLISHED, "en", "t", "u", "public");

        assertEquals("", post.getAuthorAcct());
        assertEquals("", post.getAuthorDisplayName());
    }

    /** Partition: a null timestamp becomes the epoch marker. */
    @Test
    public void nullCreatedAtBecomesEpoch() {
        Post post = new Post("1", "a", "A", null, "en", "t", "u", "public");

        assertEquals(Instant.EPOCH, post.getCreatedAt());
    }

    /** Partition: a null language becomes "unknown". */
    @Test
    public void nullLanguageBecomesUnknown() {
        Post post = new Post("1", "a", "A", PUBLISHED, null, "t", "u", "public");

        assertEquals("unknown", post.getLanguage());
    }

    /**
     * Partition: a blank language, the second operand of the {@code ||}, which
     * the null case short-circuits past.
     */
    @Test
    public void blankLanguageBecomesUnknown() {
        Post post = new Post("1", "a", "A", PUBLISHED, "  ", "t", "u", "public");

        assertEquals("unknown", post.getLanguage());
    }

    /** Partition: null content, url and visibility all become the empty string. */
    @Test
    public void nullTextFieldsBecomeEmptyStrings() {
        Post post = new Post("1", "a", "A", PUBLISHED, "en", null, null, null);

        assertEquals("", post.getContentText());
        assertEquals("", post.getUrl());
        assertEquals("", post.getVisibility());
    }

    /** A real timestamp is formatted for display in UTC. */
    @Test
    public void formatsARealTimestampForDisplay() {
        assertEquals("2026-11-03 02:45 UTC", complete().getCreatedAtDisplay());
    }

    /**
     * The epoch marker is reported as "unknown" rather than printing
     * 1 January 1970, which on screen would look like real data.
     */
    @Test
    public void epochTimestampDisplaysAsUnknown() {
        Post post = new Post("1", "a", "A", null, "en", "t", "u", "public");

        assertEquals("unknown", post.getCreatedAtDisplay());
    }

    /** Partition for equals: the same instance. */
    @Test
    public void equalsIsReflexive() {
        Post post = complete();

        assertTrue(post.equals(post));
    }

    /**
     * Partition for equals: a different post with the same id.
     *
     * <p>Identity is the Mastodon status id alone, so the same status built from
     * two different sources compares equal. That is what will let Delivery 2
     * de-duplicate a post arriving by both REST and streaming.</p>
     */
    @Test
    public void postsWithTheSameIdAreEqualEvenWhenOtherFieldsDiffer() {
        Post fromRest = new Post("42", "alice", "Alice", PUBLISHED, "en", "one", "u1", "public");
        Post fromStream = new Post("42", "bob", "Bob", Instant.EPOCH, "de", "two", "u2", "unlisted");

        assertEquals(fromRest, fromStream);
        assertEquals(fromStream, fromRest);
        assertEquals(fromRest.hashCode(), fromStream.hashCode());
    }

    /** Partition for equals: a different id. */
    @Test
    public void postsWithDifferentIdsAreNotEqual() {
        Post one = new Post("1", "a", "A", PUBLISHED, "en", "t", "u", "public");
        Post two = new Post("2", "a", "A", PUBLISHED, "en", "t", "u", "public");

        assertNotEquals(one, two);
    }

    /** Partition for equals: null. */
    @Test
    public void postIsNotEqualToNull() {
        assertFalse(complete().equals(null));
    }

    /** Partition for equals: an object of another type. */
    @Test
    public void postIsNotEqualToAnotherType() {
        assertFalse(complete().equals("117550212929159759"));
    }

    /** toString reports the id, handle and language for diagnostics. */
    @Test
    public void toStringReportsIdHandleAndLanguage() {
        assertEquals("Post{id=117550212929159759, author=nearskill, language=en}",
                complete().toString());
    }
}

package models;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * Tests for {@link AuthorStat}, covering every branch of {@code equals}.
 *
 * <p>GenAI disclosure: drafted with Claude (Anthropic), reviewed by the author.</p>
 *
 * @author Jeyasurya Chandrasekaran
 */
public class AuthorStatTest {

    /** Reference statistic used by most tests. */
    private final AuthorStat stat = new AuthorStat("alice", "Alice", 3);

    /**
     * Getters return the constructor values.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void getters_returnConstructorValues() {
        assertEquals("alice", stat.getAcct());
        assertEquals("Alice", stat.getDisplayName());
        assertEquals(3, stat.getPostCount());
    }

    /**
     * An instance is equal to itself.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void equals_sameInstance_true() {
        assertTrue(stat.equals(stat));
    }

    /**
     * Instances with identical fields are equal and share a hash code.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void equals_sameValues_trueAndSameHash() {
        AuthorStat copy = new AuthorStat("alice", "Alice", 3);
        assertTrue(stat.equals(copy));
        assertEquals(stat.hashCode(), copy.hashCode());
    }

    /**
     * An object of another type is not equal.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void equals_otherType_false() {
        assertFalse(stat.equals("alice"));
    }

    /**
     * Null is not equal.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void equals_null_false() {
        assertFalse(stat.equals(null));
    }

    /**
     * A different post count is not equal.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void equals_differentCount_false() {
        assertNotEquals(stat, new AuthorStat("alice", "Alice", 4));
    }

    /**
     * A different account is not equal.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void equals_differentAcct_false() {
        assertNotEquals(stat, new AuthorStat("bob", "Alice", 3));
    }

    /**
     * A different display name is not equal.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void equals_differentDisplayName_false() {
        assertNotEquals(stat, new AuthorStat("alice", "Al", 3));
    }

    /**
     * toString shows all fields.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void toString_containsAllFields() {
        assertEquals("AuthorStat{alice, Alice, 3}", stat.toString());
    }
}

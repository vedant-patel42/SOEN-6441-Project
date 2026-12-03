package actors;

import actors.AuthorMessages.AnalyzeAuthors;
import actors.AuthorMessages.AuthorsResult;
import models.AuthorStat;
import models.Post;
import org.apache.pekko.actor.testkit.typed.javadsl.ActorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/**
 * Unit tests for the message classes in {@link AuthorMessages}.
 *
 * <p>Equivalence classes for each record: valid values, {@code null} list,
 * {@code null} required field, and a list changed by the sender after the
 * message was built.</p>
 *
 * @author Jeyasurya Chandrasekaran
 */
public class AuthorMessagesTest {

    /** Provides a real {@code ActorRef} for the {@code replyTo} field. */
    private static ActorTestKit testKit;

    /**
     * Starts the shared actor system.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @BeforeClass
    public static void startActorSystem() {
        testKit = ActorTestKit.create();
    }

    /**
     * Shuts the actor system down so the build terminates cleanly.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @AfterClass
    public static void stopActorSystem() {
        testKit.shutdownTestKit();
    }

    /**
     * Builds a test post by the given author.
     *
     * @param acct author account
     * @return a post by that author
     * @author Jeyasurya Chandrasekaran
     */
    private static Post post(String acct) {
        return new Post("1", acct, acct, Instant.parse("2026-11-05T10:00:00Z"), "en",
                "text", "https://mastodon.social/@x/1", "public");
    }

    /**
     * A valid request keeps its hashtag, posts and reply address.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void analyzeAuthorsKeepsItsValues() {
        TestProbe<AuthorsResult> probe = testKit.createTestProbe(AuthorsResult.class);

        AnalyzeAuthors message = new AnalyzeAuthors("java", List.of(post("alice")), probe.getRef());

        assertEquals("java", message.hashtag());
        assertEquals(List.of(post("alice")), message.posts());
        assertEquals(probe.getRef(), message.replyTo());
    }

    /**
     * A {@code null} post list becomes an empty list.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void analyzeAuthorsTreatsNullPostsAsEmpty() {
        TestProbe<AuthorsResult> probe = testKit.createTestProbe(AuthorsResult.class);

        assertEquals(List.of(), new AnalyzeAuthors("java", null, probe.getRef()).posts());
    }

    /**
     * Changing the sender's list afterwards does not change the message.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void analyzeAuthorsCopiesThePosts() {
        TestProbe<AuthorsResult> probe = testKit.createTestProbe(AuthorsResult.class);
        List<Post> posts = new ArrayList<>(List.of(post("alice")));

        AnalyzeAuthors message = new AnalyzeAuthors("java", posts, probe.getRef());
        posts.add(post("bob"));

        assertEquals(1, message.posts().size());
        assertThrows(UnsupportedOperationException.class, () -> message.posts().add(post("bob")));
    }

    /**
     * A {@code null} hashtag is rejected.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void analyzeAuthorsRejectsNullHashtag() {
        TestProbe<AuthorsResult> probe = testKit.createTestProbe(AuthorsResult.class);

        assertThrows(NullPointerException.class,
                () -> new AnalyzeAuthors(null, List.of(), probe.getRef()));
    }

    /**
     * A {@code null} reply address is rejected.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void analyzeAuthorsRejectsNullReplyTo() {
        assertThrows(NullPointerException.class,
                () -> new AnalyzeAuthors("java", List.of(), null));
    }

    /**
     * A valid result keeps its hashtag and authors.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void authorsResultKeepsItsValues() {
        AuthorsResult result = new AuthorsResult("java",
                List.of(new AuthorStat("alice", "Alice", 2)));

        assertEquals("java", result.hashtag());
        assertEquals(List.of(new AuthorStat("alice", "Alice", 2)), result.authors());
    }

    /**
     * A {@code null} author list becomes an empty list.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void authorsResultTreatsNullAuthorsAsEmpty() {
        assertEquals(List.of(), new AuthorsResult("java", null).authors());
    }

    /**
     * Changing the original author list afterwards does not change the result.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void authorsResultCopiesTheAuthors() {
        List<AuthorStat> authors = new ArrayList<>(List.of(new AuthorStat("alice", "Alice", 2)));

        AuthorsResult result = new AuthorsResult("java", authors);
        authors.clear();

        assertEquals(List.of(new AuthorStat("alice", "Alice", 2)), result.authors());
    }

    /**
     * A {@code null} hashtag in a result is rejected.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void authorsResultRejectsNullHashtag() {
        assertThrows(NullPointerException.class, () -> new AuthorsResult(null, List.of()));
    }

    /**
     * Two results with the same values are equal, which is what lets the actor
     * tests use {@code expectMessage} with an exact expected reply.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void resultsWithSameValuesAreEqual() {
        assertEquals(new AuthorsResult("java", List.of(new AuthorStat("bob", "Bob", 1))),
                new AuthorsResult("java", new ArrayList<>(List.of(new AuthorStat("bob", "Bob", 1)))));
    }
}

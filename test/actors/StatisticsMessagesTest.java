package actors;

import actors.StatisticsMessages.ComputeStatistics;
import actors.StatisticsMessages.StatisticsResult;
import models.Post;
import models.PostStatistics;
import org.apache.pekko.actor.testkit.typed.javadsl.ActorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;

/**
 * Unit tests for the message classes in {@link StatisticsMessages}.
 *
 * <p>Equivalence classes for the post list of {@link ComputeStatistics}:
 * {@code null}, empty, non-empty. Required fields: present or
 * {@code null}.</p>
 *
 * @author Om Patel
 */
public class StatisticsMessagesTest {

    /** Shared actor system, used here only to obtain a real {@code ActorRef}. */
    private static ActorTestKit testKit;

    /**
     * Starts the shared actor system.
     *
     * @author Om Patel
     */
    @BeforeClass
    public static void startActorSystem() {
        testKit = ActorTestKit.create();
    }

    /**
     * Shuts the actor system down so the build terminates cleanly.
     *
     * @author Om Patel
     */
    @AfterClass
    public static void stopActorSystem() {
        testKit.shutdownTestKit();
    }

    /**
     * Creates a simple post for the tests.
     *
     * @param id the post id and content
     * @return a post
     * @author Om Patel
     */
    private static Post post(String id) {
        return new Post(id, "user" + id, "User " + id, Instant.EPOCH, "en", id, "", "public");
    }

    /**
     * A {@code null} post list becomes an empty list.
     *
     * @author Om Patel
     */
    @Test
    public void nullPostsBecomeEmptyList() {
        TestProbe<StatisticsResult> probe = testKit.createTestProbe(StatisticsResult.class);
        ComputeStatistics message = new ComputeStatistics("java", null, probe.getRef());
        assertEquals(List.of(), message.posts());
    }

    /**
     * The message keeps its own copy, so changing the original list
     * afterwards does not change the message.
     *
     * @author Om Patel
     */
    @Test
    public void postsAreCopied() {
        TestProbe<StatisticsResult> probe = testKit.createTestProbe(StatisticsResult.class);
        List<Post> original = new ArrayList<>(List.of(post("1")));
        ComputeStatistics message = new ComputeStatistics("java", original, probe.getRef());

        original.add(post("2"));

        assertEquals(1, message.posts().size());
        assertEquals("1", message.posts().get(0).getContentText());
    }

    /**
     * The post list inside a message cannot be modified.
     *
     * @author Om Patel
     */
    @Test
    public void postsAreUnmodifiable() {
        TestProbe<StatisticsResult> probe = testKit.createTestProbe(StatisticsResult.class);
        ComputeStatistics message = new ComputeStatistics("java", List.of(post("1")), probe.getRef());
        assertThrows(UnsupportedOperationException.class, () -> message.posts().add(post("2")));
    }

    /**
     * The hashtag and reply address are kept as given.
     *
     * @author Om Patel
     */
    @Test
    public void keepsHashtagAndReplyTo() {
        TestProbe<StatisticsResult> probe = testKit.createTestProbe(StatisticsResult.class);
        ComputeStatistics message = new ComputeStatistics("java", List.of(), probe.getRef());
        assertEquals("java", message.hashtag());
        assertEquals(probe.getRef(), message.replyTo());
    }

    /**
     * A request without hashtag or reply address is rejected.
     *
     * @author Om Patel
     */
    @Test
    public void computeStatisticsRejectsMissingFields() {
        TestProbe<StatisticsResult> probe = testKit.createTestProbe(StatisticsResult.class);
        assertThrows(NullPointerException.class,
                () -> new ComputeStatistics(null, List.of(), probe.getRef()));
        assertThrows(NullPointerException.class,
                () -> new ComputeStatistics("java", List.of(), null));
    }

    /**
     * A result keeps its values, and two results with the same values are
     * equal.
     *
     * @author Om Patel
     */
    @Test
    public void statisticsResultValuesAndEquality() {
        PostStatistics stats = new PostStatistics(3, 1, 1, 1, 0);
        StatisticsResult result = new StatisticsResult("java", stats);

        assertEquals("java", result.hashtag());
        assertEquals(stats, result.statistics());
        assertEquals(new StatisticsResult("java", new PostStatistics(3, 1, 1, 1, 0)), result);
        assertNotEquals(new StatisticsResult("scala", stats), result);
    }

    /**
     * A result without hashtag or statistics is rejected.
     *
     * @author Om Patel
     */
    @Test
    public void statisticsResultRejectsMissingFields() {
        assertThrows(NullPointerException.class,
                () -> new StatisticsResult(null, PostStatistics.empty()));
        assertThrows(NullPointerException.class,
                () -> new StatisticsResult("java", null));
    }
}
package actors;

import actors.StatisticsMessages.Command;
import actors.StatisticsMessages.ComputeStatistics;
import actors.StatisticsMessages.StatisticsResult;
import models.Post;
import models.PostStatistics;
import models.Sentiment;
import org.apache.pekko.actor.testkit.typed.javadsl.ActorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import services.analysis.StatisticsAnalyzer;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertThrows;

/**
 * Pekko TestKit tests for {@link StatisticsActor}.
 *
 * <p>The sentiment of each post comes from a stub classifier (a fixed
 * answer per post id), so no real sentiment analysis or Mastodon call is
 * involved. Equivalence classes: no posts, {@code null} posts, mixed
 * sentiments, several requests in a row, several senders, and a failure
 * during processing (supervision).</p>
 *
 * @author Om Patel
 */
public class StatisticsActorTest {

    /** One actor system for the whole class. */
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
     * Creates a post whose content is its id, so the stub can recognise it.
     *
     * @param id the post id and content
     * @return a post
     * @author Om Patel
     */
    private static Post post(String id) {
        return new Post(id, "user" + id, "User " + id, Instant.EPOCH, "en", id, "", "public");
    }

    /**
     * Creates an analyzer whose classifier answers from the given map.
     *
     * @param answers sentiment for each post id
     * @return the analyzer
     * @author Om Patel
     */
    private static StatisticsAnalyzer analyzerWith(Map<String, Sentiment> answers) {
        return new StatisticsAnalyzer(p -> answers.get(p.getContentText()));
    }

    /**
     * An analyzer that fails on its first call and works normally after
     * that, used to check that the actor is restarted.
     *
     * @author Om Patel
     */
    private static final class FailOnceAnalyzer extends StatisticsAnalyzer {

        /** Whether the first, failing call has already happened. */
        private final AtomicBoolean failed = new AtomicBoolean(false);

        /**
         * Creates the analyzer; every post is classified as happy.
         *
         * @author Om Patel
         */
        FailOnceAnalyzer() {
            super(p -> Sentiment.HAPPY);
        }

        /**
         * Throws on the first call, then delegates to the real analysis.
         *
         * @param posts the posts to analyse
         * @return the statistics, from the second call on
         * @author Om Patel
         */
        @Override
        public PostStatistics analyze(List<Post> posts) {
            if (failed.compareAndSet(false, true)) {
                throw new IllegalStateException("simulated failure");
            }
            return super.analyze(posts);
        }
    }

    /**
     * A {@code null} analyzer is rejected when the behavior is created.
     *
     * @author Om Patel
     */
    @Test
    public void createRejectsNullAnalyzer() {
        assertThrows(NullPointerException.class, () -> StatisticsActor.create(null));
    }

    /**
     * For a mix of sentiments, the actor replies with the exact counts and
     * the hashtag of the request.
     *
     * @author Om Patel
     */
    @Test
    public void repliesWithStatisticsForMixedPosts() {
        ActorRef<Command> actor = testKit.spawn(StatisticsActor.create(analyzerWith(Map.of(
                "1", Sentiment.HAPPY,
                "2", Sentiment.HAPPY,
                "3", Sentiment.SAD,
                "4", Sentiment.NEUTRAL))));
        TestProbe<StatisticsResult> probe = testKit.createTestProbe(StatisticsResult.class);

        actor.tell(new ComputeStatistics("java",
                List.of(post("1"), post("2"), post("3"), post("4")), probe.getRef()));

        probe.expectMessage(new StatisticsResult("java", new PostStatistics(4, 2, 1, 1, 0)));
    }

    /**
     * With no posts, the actor replies with empty statistics.
     *
     * @author Om Patel
     */
    @Test
    public void repliesWithEmptyStatisticsForNoPosts() {
        ActorRef<Command> actor = testKit.spawn(StatisticsActor.create(analyzerWith(Map.of())));
        TestProbe<StatisticsResult> probe = testKit.createTestProbe(StatisticsResult.class);

        actor.tell(new ComputeStatistics("java", List.of(), probe.getRef()));

        probe.expectMessage(new StatisticsResult("java", PostStatistics.empty()));
    }

    /**
     * A {@code null} post list is treated as empty.
     *
     * @author Om Patel
     */
    @Test
    public void repliesWithEmptyStatisticsForNullPosts() {
        ActorRef<Command> actor = testKit.spawn(StatisticsActor.create(analyzerWith(Map.of())));
        TestProbe<StatisticsResult> probe = testKit.createTestProbe(StatisticsResult.class);

        actor.tell(new ComputeStatistics("java", null, probe.getRef()));

        probe.expectMessage(new StatisticsResult("java", PostStatistics.empty()));
    }

    /**
     * When new posts arrive, the sender asks again with the longer list,
     * and each request gets its own up-to-date answer.
     *
     * @author Om Patel
     */
    @Test
    public void answersEveryRequestInOrder() {
        ActorRef<Command> actor = testKit.spawn(StatisticsActor.create(analyzerWith(Map.of(
                "1", Sentiment.HAPPY, "2", Sentiment.SAD))));
        TestProbe<StatisticsResult> probe = testKit.createTestProbe(StatisticsResult.class);

        actor.tell(new ComputeStatistics("java", List.of(post("1")), probe.getRef()));
        actor.tell(new ComputeStatistics("java", List.of(post("1"), post("2")), probe.getRef()));

        probe.expectMessage(new StatisticsResult("java", new PostStatistics(1, 1, 0, 0, 0)));
        probe.expectMessage(new StatisticsResult("java", new PostStatistics(2, 1, 1, 0, 0)));
    }

    /**
     * Each reply goes only to the sender named in its own request.
     *
     * @author Om Patel
     */
    @Test
    public void repliesToTheRightSender() {
        ActorRef<Command> actor = testKit.spawn(StatisticsActor.create(analyzerWith(Map.of(
                "1", Sentiment.HAPPY, "2", Sentiment.SAD))));
        TestProbe<StatisticsResult> first = testKit.createTestProbe(StatisticsResult.class);
        TestProbe<StatisticsResult> second = testKit.createTestProbe(StatisticsResult.class);

        actor.tell(new ComputeStatistics("java", List.of(post("1")), first.getRef()));
        actor.tell(new ComputeStatistics("scala", List.of(post("2")), second.getRef()));

        first.expectMessage(new StatisticsResult("java", new PostStatistics(1, 1, 0, 0, 0)));
        second.expectMessage(new StatisticsResult("scala", new PostStatistics(1, 0, 1, 0, 0)));
        first.expectNoMessage();
    }

    /**
     * If processing a message throws, the actor is restarted by its
     * supervisor: the failed request gets no reply, and the next request
     * is answered normally.
     *
     * @author Om Patel
     */
    @Test
    public void restartsAfterFailureAndKeepsWorking() {
        ActorRef<Command> actor = testKit.spawn(StatisticsActor.create(new FailOnceAnalyzer()));
        TestProbe<StatisticsResult> probe = testKit.createTestProbe(StatisticsResult.class);

        actor.tell(new ComputeStatistics("java", List.of(post("1")), probe.getRef()));
        probe.expectNoMessage();

        actor.tell(new ComputeStatistics("java", List.of(post("1"), post("2")), probe.getRef()));
        probe.expectMessage(new StatisticsResult("java", new PostStatistics(2, 2, 0, 0, 0)));
    }
}
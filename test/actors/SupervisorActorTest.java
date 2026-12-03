package actors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

import models.AuthorStat;
import models.Post;
import org.apache.pekko.actor.testkit.typed.javadsl.ActorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import services.analysis.AuthorAnalyzer;
import services.analysis.ReadabilityAnalyzer;
import services.analysis.ReadabilityScore;
import services.analysis.SentimentAnalyzer;
import services.analysis.StatisticsAnalyzer;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests for {@link SupervisorActor}, including the failure strategy.
 *
 * <p>The interesting test here is {@link #restartsAFailedChildAndKeepsServing()},
 * which proves the strategy actually works rather than merely being declared.
 * It does that with a {@link FailingOnceAnalyzer} &mdash; a real
 * {@link ReadabilityAnalyzer} subclass whose first call throws and whose later
 * calls behave normally. Sending one analysis request therefore kills the child
 * actor, and sending a second shows the supervisor rebuilt it.</p>
 *
 * <p><strong>A stack trace in the test output is expected.</strong> Pekko logs
 * the failure that triggers a restart, so a deliberate
 * {@code IllegalStateException} appears while these tests pass. It is the
 * supervision working, not a broken test.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "JUnit tests
 * for a Pekko Typed supervisor actor proving a restart strategy using
 * ActorTestKit". Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
public class SupervisorActorTest {

    /** One ActorSystem for the class. */
    private static ActorTestKit testKit;

    /** Starts the shared ActorSystem. */
    @BeforeClass
    public static void startActorSystem() {
        testKit = ActorTestKit.create();
    }

    /** Shuts the ActorSystem down so the build terminates cleanly. */
    @AfterClass
    public static void stopActorSystem() {
        testKit.shutdownTestKit();
    }

    /**
     * An analyser whose first {@code analyzeOverview} throws.
     *
     * <p>Subclassing the real analyser rather than writing a stand-in keeps the
     * successful path genuine: after the first call this behaves exactly as
     * production does, so the second request is scored for real.</p>
     */
    private static final class FailingOnceAnalyzer extends ReadabilityAnalyzer {

        /** Counts calls; atomic because actors run on dispatcher threads. */
        private final AtomicInteger calls = new AtomicInteger();

        @Override
        public ReadabilityScore analyzeOverview(List<Post> posts) {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalStateException(
                        "deliberate failure for the supervision test");
            }
            return super.analyzeOverview(posts);
        }
    }
    /**
     * An analyzer that always fails, forcing the readability actor to exceed
     * the supervisor's restart limit.
     */
    private static final class AlwaysFailingAnalyzer extends ReadabilityAnalyzer {

        private final AtomicInteger calls = new AtomicInteger();

        @Override
        public ReadabilityScore analyzeOverview(List<Post> posts) {
            calls.incrementAndGet();
            throw new IllegalStateException(
                    "deliberate repeated failure for the supervision test");
        }
    }

    /**
     * Builds a post with the given id and text.
     *
     * @param id   Mastodon status id
     * @param text the post's plain-text content
     * @return a post carrying that id and text
     */
    private Post postWith(String id, String text) {
        return new Post(id, "someone", "Someone", null, "en",
                text, "https://example.com/" + id, "public");
    }

    /**
     * Builds the supervisor behaviour with a chosen readability analyser and
     * the real analysers for the other two tasks.
     *
     * <p>The readability analyser is the parameter because it is the one these
     * tests make fail; the other two are production classes with no state, so
     * there is nothing to fake. Note that {@code StatisticsAnalyzer} takes the
     * sentiment analyser as its classifier, which is the same wiring Guice
     * performs through {@code @ImplementedBy(SentimentAnalyzer.class)}.</p>
     *
     * @param readability the readability analyser to give the child
     * @return the supervisor behaviour, ready to spawn
     */
    private static Behavior<SupervisorActor.Command> supervisorWith(
            ReadabilityAnalyzer readability) {
        SentimentAnalyzer sentiment = new SentimentAnalyzer();
        return SupervisorActor.create(readability, sentiment, new StatisticsAnalyzer(sentiment),
                new AuthorAnalyzer());
    }

    /**
     * Asks the supervisor for its task actors.
     *
     * @param supervisor the supervisor to ask
     * @return the three references
     */
    private static SupervisorActor.TaskActors taskActorsOf(
            ActorRef<SupervisorActor.Command> supervisor) {
        TestProbe<SupervisorActor.TaskActors> actors = testKit.createTestProbe();
        supervisor.tell(new SupervisorActor.GetTaskActors(actors.getRef()));
        return actors.receiveMessage();
    }

    /** The supervisor spawns the readability actor and hands it back. */
    @Test
    public void handsBackAWorkingReadabilityActor() {
        ActorRef<SupervisorActor.Command> supervisor =
                testKit.spawn(supervisorWith(new ReadabilityAnalyzer()));
        TestProbe<SupervisorActor.TaskActors> actors = testKit.createTestProbe();

        supervisor.tell(new SupervisorActor.GetTaskActors(actors.getRef()));
        ActorRef<ReadabilityActor.Command> readability =
                actors.receiveMessage().readability;

        assertNotNull(readability);

        TestProbe<ReadabilityActor.Result> results = testKit.createTestProbe();
        readability.tell(new ReadabilityActor.Analyze("java",
                Collections.singletonList(postWith("1", "Java is fun.")),
                results.getRef()));

        assertEquals(3, results.receiveMessage().overview.getWords());
    }

    /**
     * The task actors are spawned once and shared.
     *
     * <p>Two requests must return the same reference. A supervisor that spawned
     * a fresh actor per request would still work, but it would defeat the point
     * of a stateless shared actor and would eventually collide on actor
     * names.</p>
     */
    @Test
    public void taskActorsAreSpawnedOnceAndShared() {
        ActorRef<SupervisorActor.Command> supervisor =
                testKit.spawn(supervisorWith(new ReadabilityAnalyzer()));
        TestProbe<SupervisorActor.TaskActors> actors = testKit.createTestProbe();

        supervisor.tell(new SupervisorActor.GetTaskActors(actors.getRef()));
        ActorRef<ReadabilityActor.Command> first = actors.receiveMessage().readability;

        supervisor.tell(new SupervisorActor.GetTaskActors(actors.getRef()));
        ActorRef<ReadabilityActor.Command> second = actors.receiveMessage().readability;

        assertSame(first, second);
    }

    /**
     * The failure strategy works: a child that throws is rebuilt and serves
     * the next request.
     *
     * <p>This is the guideline "errors and exceptions must be handled in a
     * supervisor actor, which must define a failure handling strategy"
     * demonstrated rather than asserted. Three things happen in order:</p>
     *
     * <ol>
     *   <li>the first request makes the analyser throw, so the child dies and
     *       <em>no reply arrives</em> &mdash; the message that caused the
     *       failure is lost, which is why {@code expectNoMessage} is the
     *       correct assertion and not a workaround;</li>
     *   <li>the supervisor restarts the child, replacing its behaviour;</li>
     *   <li>the second request is answered normally &mdash; <strong>through the
     *       same {@code ActorRef}</strong>, because a restart swaps the
     *       behaviour behind a reference without invalidating it. Callers hold
     *       references across failures and never learn one happened.</li>
     * </ol>
     */
    @Test
    public void restartsAFailedChildAndKeepsServing() {
        ActorRef<SupervisorActor.Command> supervisor =
                testKit.spawn(supervisorWith(new FailingOnceAnalyzer()));
        TestProbe<SupervisorActor.TaskActors> actors = testKit.createTestProbe();

        supervisor.tell(new SupervisorActor.GetTaskActors(actors.getRef()));
        ActorRef<ReadabilityActor.Command> readability =
                actors.receiveMessage().readability;

        TestProbe<ReadabilityActor.Result> results = testKit.createTestProbe();
        List<Post> posts = Collections.singletonList(postWith("1", "Java is fun."));

        readability.tell(new ReadabilityActor.Analyze("java", posts, results.getRef()));
        results.expectNoMessage();

        readability.tell(new ReadabilityActor.Analyze("java", posts, results.getRef()));
        ReadabilityActor.Result afterRestart = results.receiveMessage();

        assertFalse(afterRestart.overview.isEmpty());
        assertEquals(3, afterRestart.overview.getWords());
    }

    /**
     * The supervisor itself survives a child's failure.
     *
     * <p>A dead analysis actor should cost one panel, not every connected user.
     * The supervisor keeps answering, which is also what lets a later request
     * pick up the restarted child.</p>
     */
    @Test
    public void supervisorKeepsRunningAfterAChildFails() {
        ActorRef<SupervisorActor.Command> supervisor =
                testKit.spawn(supervisorWith(new FailingOnceAnalyzer()));
        TestProbe<SupervisorActor.TaskActors> actors = testKit.createTestProbe();

        supervisor.tell(new SupervisorActor.GetTaskActors(actors.getRef()));
        ActorRef<ReadabilityActor.Command> readability =
                actors.receiveMessage().readability;

        TestProbe<ReadabilityActor.Result> results = testKit.createTestProbe();
        readability.tell(new ReadabilityActor.Analyze("java",
                Collections.singletonList(postWith("1", "Java is fun.")),
                results.getRef()));
        results.expectNoMessage();

        supervisor.tell(new SupervisorActor.GetTaskActors(actors.getRef()));

        assertNotNull(actors.receiveMessage().readability);
    }

    /**
     * The supervisor spawns the sentiment actor and hands back a working one.
     *
     * <p>Vatsal's individual part. The assertion goes through the actor to the
     * real analyser rather than merely checking the reference is non-null,
     * because a reference to an actor that cannot answer is worth nothing.</p>
     */
    @Test
    public void handsBackAWorkingSentimentActor() {
        ActorRef<SupervisorActor.Command> supervisor =
                testKit.spawn(supervisorWith(new ReadabilityAnalyzer()));

        ActorRef<SentimentActor.Command> sentiment = taskActorsOf(supervisor).sentiment;
        assertNotNull(sentiment);

        TestProbe<SentimentActor.Result> results = testKit.createTestProbe();
        sentiment.tell(new SentimentActor.Analyze("java",
                Collections.singletonList(postWith("1", "Java is fun.")),
                results.getRef()));

        assertEquals("java", results.receiveMessage().hashtag);
    }

    /**
     * The supervisor spawns the statistics actor and hands back a working one.
     *
     * <p>Om's individual part. One post in, one post counted.</p>
     */
    @Test
    public void handsBackAWorkingStatisticsActor() {
        ActorRef<SupervisorActor.Command> supervisor =
                testKit.spawn(supervisorWith(new ReadabilityAnalyzer()));

        ActorRef<StatisticsMessages.Command> statistics = taskActorsOf(supervisor).statistics;
        assertNotNull(statistics);

        TestProbe<StatisticsMessages.StatisticsResult> results = testKit.createTestProbe();
        statistics.tell(new StatisticsMessages.ComputeStatistics("java",
                Collections.singletonList(postWith("1", "Java is fun.")),
                results.getRef()));

        assertEquals(1, results.receiveMessage().statistics().getTotal());
    }

    /**
     * All three task actors are shared, not just the readability one.
     *
     * <p>Spawning a fresh set per request would eventually collide on actor
     * names, since a name is unique per system.</p>
     */
    @Test
    public void allThreeTaskActorsAreSharedAcrossRequests() {
        ActorRef<SupervisorActor.Command> supervisor =
                testKit.spawn(supervisorWith(new ReadabilityAnalyzer()));

        SupervisorActor.TaskActors first = taskActorsOf(supervisor);
        SupervisorActor.TaskActors second = taskActorsOf(supervisor);

        assertSame(first.readability, second.readability);
        assertSame(first.sentiment, second.sentiment);
        assertSame(first.statistics, second.statistics);
        assertSame(first.authors, second.authors);
    }

    /**
     * One failing child does not take the others with it.
     *
     * <p>This is the point of supervising each behaviour separately rather than
     * letting one failure propagate: the readability actor dies and restarts
     * while the sentiment actor, which was never involved, keeps answering.</p>
     */
    @Test
    public void aFailingChildDoesNotAffectItsSiblings() {
        ActorRef<SupervisorActor.Command> supervisor =
                testKit.spawn(supervisorWith(new FailingOnceAnalyzer()));
        SupervisorActor.TaskActors actors = taskActorsOf(supervisor);

        TestProbe<ReadabilityActor.Result> readabilityResults = testKit.createTestProbe();
        actors.readability.tell(new ReadabilityActor.Analyze("java",
                Collections.singletonList(postWith("1", "Java is fun.")),
                readabilityResults.getRef()));
        readabilityResults.expectNoMessage();

        TestProbe<SentimentActor.Result> sentimentResults = testKit.createTestProbe();
        actors.sentiment.tell(new SentimentActor.Analyze("java",
                Collections.singletonList(postWith("1", "Java is fun.")),
                sentimentResults.getRef()));

        assertEquals("java", sentimentResults.receiveMessage().hashtag);
    }

    /**
     * An author analyser whose first {@code topAuthors} call throws and whose
     * later calls behave normally.
     *
     * @author Jeyasurya Chandrasekaran
     */
    private static final class FailingOnceAuthorAnalyzer extends AuthorAnalyzer {

        /** Counts calls; atomic because actors run on dispatcher threads. */
        private final AtomicInteger calls = new AtomicInteger();

        /**
         * Throws on the first call, then delegates to the real analysis.
         *
         * @param posts the posts to rank
         * @return the top authors, from the second call on
         * @author Jeyasurya Chandrasekaran
         */
        @Override
        public List<AuthorStat> topAuthors(List<Post> posts) {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalStateException(
                        "deliberate failure for the supervision test");
            }
            return super.topAuthors(posts);
        }
    }

    /**
     * The supervisor spawns the author analysis actor and hands back a working one.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void handsBackAWorkingAuthorActor() {
        ActorRef<SupervisorActor.Command> supervisor =
                testKit.spawn(supervisorWith(new ReadabilityAnalyzer()));

        ActorRef<AuthorMessages.Command> authors = taskActorsOf(supervisor).authors;
        assertNotNull(authors);

        TestProbe<AuthorMessages.AuthorsResult> results = testKit.createTestProbe();
        authors.tell(new AuthorMessages.AnalyzeAuthors("java",
                Collections.singletonList(postWith("1", "Java is fun.")),
                results.getRef()));

        results.expectMessage(new AuthorMessages.AuthorsResult("java",
                List.of(new AuthorStat("someone", "Someone", 1))));
    }

    /**
     * The supervisor's restart strategy also covers the author analysis actor:
     * the failed request gets no reply, and the next one, through the same
     * reference, is answered.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void restartsAFailedAuthorActorAndKeepsServing() {
        SentimentAnalyzer sentiment = new SentimentAnalyzer();
        ActorRef<SupervisorActor.Command> supervisor = testKit.spawn(SupervisorActor.create(
                new ReadabilityAnalyzer(), sentiment, new StatisticsAnalyzer(sentiment),
                new FailingOnceAuthorAnalyzer()));
        ActorRef<AuthorMessages.Command> authors = taskActorsOf(supervisor).authors;

        TestProbe<AuthorMessages.AuthorsResult> results = testKit.createTestProbe();
        List<Post> posts = Collections.singletonList(postWith("1", "Java is fun."));

        authors.tell(new AuthorMessages.AnalyzeAuthors("java", posts, results.getRef()));
        results.expectNoMessage();

        authors.tell(new AuthorMessages.AnalyzeAuthors("java", posts, results.getRef()));
        results.expectMessage(new AuthorMessages.AuthorsResult("java",
                List.of(new AuthorStat("someone", "Someone", 1))));
    }

    /**
     * The restart limit is bounded, not infinite.
     *
     * <p>Pins the two constants. A bare {@code restart()} retries forever, so a
     * child that fails on every message would loop endlessly and bury its own
     * cause in the log.</p>
     */
    @Test
    public void restartsAreLimitedRatherThanUnbounded() {
        assertEquals(5, SupervisorActor.MAX_RESTARTS);
        assertEquals(Duration.ofMinutes(1), SupervisorActor.RESTART_WINDOW);
    }

    /**
     * When a child exceeds its restart limit, it terminates and the supervisor
     * continues running.
     */
    @Test
    public void stopsChildAfterRestartLimitAndKeepsSupervisorRunning() {
        AlwaysFailingAnalyzer analyzer = new AlwaysFailingAnalyzer();

        ActorRef<SupervisorActor.Command> supervisor =
                testKit.spawn(supervisorWith(analyzer));

        SupervisorActor.TaskActors actors = taskActorsOf(supervisor);
        ActorRef<ReadabilityActor.Command> readability = actors.readability;

        TestProbe<ReadabilityActor.Result> results = testKit.createTestProbe();

        List<Post> posts = Collections.singletonList(
                postWith("1", "Java is fun."));

        // Five restarts are allowed. The next failure should stop the child.
        for (int i = 0; i <= SupervisorActor.MAX_RESTARTS; i++) {
            readability.tell(new ReadabilityActor.Analyze(
                    "java", posts, results.getRef()));
        }

        // Verify that the child eventually terminates.
        testKit.createTestProbe().expectTerminated(readability, Duration.ofSeconds(5));

        // The supervisor should still respond after the child terminates.
        TestProbe<SupervisorActor.TaskActors> supervisorResponse =
                testKit.createTestProbe();

        supervisor.tell(new SupervisorActor.GetTaskActors(
                supervisorResponse.getRef()));

        SupervisorActor.TaskActors returned =
                supervisorResponse.receiveMessage();

        assertNotNull(returned);
        assertSame(readability, returned.readability);
        assertNotNull(returned.sentiment);
    }
}

package actors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

import models.Post;
import org.apache.pekko.actor.testkit.typed.javadsl.ActorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import services.analysis.ReadabilityAnalyzer;
import services.analysis.ReadabilityScore;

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

    /** The supervisor spawns the readability actor and hands it back. */
    @Test
    public void handsBackAWorkingReadabilityActor() {
        ActorRef<SupervisorActor.Command> supervisor =
                testKit.spawn(SupervisorActor.create(new ReadabilityAnalyzer()));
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
                testKit.spawn(SupervisorActor.create(new ReadabilityAnalyzer()));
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
                testKit.spawn(SupervisorActor.create(new FailingOnceAnalyzer()));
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
                testKit.spawn(SupervisorActor.create(new FailingOnceAnalyzer()));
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
}

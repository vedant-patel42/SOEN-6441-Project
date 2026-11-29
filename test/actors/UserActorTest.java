package actors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.apache.pekko.actor.testkit.typed.javadsl.ActorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.time.Duration;

/**
 * Tests for {@link UserActor}.
 *
 * <p>All of these use the asynchronous {@link ActorTestKit} rather than the
 * synchronous {@code BehaviorTestKit}, and that is forced by what is being
 * tested: a repeating timer can only be observed by letting real time pass. The
 * synchronous kit runs a behaviour on the calling thread and never advances a
 * clock, so it cannot see a tick at all.</p>
 *
 * <p>The {@link TestProbe} stands in for the WebSocket. {@code UserActor} is
 * given {@code probe.getRef()} where production gives it the stream's actor
 * reference, so every test asserts on exactly the text the browser would have
 * received. No WebSocket, no browser and no Mastodon are involved.</p>
 *
 * @author Vedant Patel
 */
public class UserActorTest {

    /** Interval used by the tests: short enough that the suite stays fast. */
    private static final Duration FAST_TICK = Duration.ofMillis(50);

    /** One ActorSystem for the whole class; starting one per test is wasteful. */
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
     * The browser is told something immediately, without waiting for a tick.
     *
     * <p>Section 4 of the deliverable requires the page to populate
     * <em>immediately</em> on a new search rather than after the first refresh.
     * This pins the constructor-time send that makes that possible; in step 4
     * the same send carries the ten latest posts.</p>
     */
    @Test
    public void announcesItselfAsSoonAsItStarts() {
        TestProbe<String> socket = testKit.createTestProbe();

        testKit.spawn(UserActor.create(socket.getRef(), FAST_TICK));

        assertEquals("connected", socket.receiveMessage());
    }

    /**
     * The server pushes without being asked. This is the whole deliverable.
     *
     * <p>Nothing in this test sends the actor a message after it starts. The
     * ticks arrive because the actor scheduled its own timer, which is what
     * distinguishes server push from the browser polling.</p>
     */
    @Test
    public void pushesToTheSocketWithoutBeingAsked() {
        TestProbe<String> socket = testKit.createTestProbe();

        testKit.spawn(UserActor.create(socket.getRef(), FAST_TICK));

        assertEquals("connected", socket.receiveMessage());
        assertEquals("tick 1", socket.receiveMessage());
    }

    /**
     * Ticks are numbered in order, which proves the count is per-actor state
     * surviving between messages rather than being recomputed each time.
     */
    @Test
    public void numbersSuccessiveTicksSequentially() {
        TestProbe<String> socket = testKit.createTestProbe();

        testKit.spawn(UserActor.create(socket.getRef(), FAST_TICK));

        assertEquals("connected", socket.receiveMessage());
        assertEquals("tick 1", socket.receiveMessage());
        assertEquals("tick 2", socket.receiveMessage());
        assertEquals("tick 3", socket.receiveMessage());
    }

    /**
     * Partition: each connection gets its own actor with its own state.
     *
     * <p>Two actors, two probes. Both start their count at one, which is what
     * "one actor instance for each user" has to mean in practice — if the
     * count were static, the second actor would start from where the first
     * left off.</p>
     */
    @Test
    public void eachConnectionCountsIndependently() {
        TestProbe<String> firstSocket = testKit.createTestProbe();
        TestProbe<String> secondSocket = testKit.createTestProbe();

        testKit.spawn(UserActor.create(firstSocket.getRef(), FAST_TICK));
        testKit.spawn(UserActor.create(secondSocket.getRef(), FAST_TICK));

        assertEquals("connected", firstSocket.receiveMessage());
        assertEquals("tick 1", firstSocket.receiveMessage());

        assertEquals("connected", secondSocket.receiveMessage());
        assertEquals("tick 1", secondSocket.receiveMessage());
    }

    /** Text from the browser is handled and answered. */
    @Test
    public void echoesTextSentByTheClient() {
        TestProbe<String> socket = testKit.createTestProbe();
        ActorRef<UserActor.Command> user =
                testKit.spawn(UserActor.create(socket.getRef(), FAST_TICK));

        assertEquals("connected", socket.receiveMessage());

        user.tell(new UserActor.FromClient("java"));

        // The timer is also firing, so the echo is somewhere among the ticks
        // rather than necessarily next. Asserting on position would make this
        // test depend on thread scheduling and fail intermittently.
        assertTrue(sawMessage(socket, "echo: java"));
    }

    /**
     * The actor stops when told, taking its timer with it.
     *
     * <p>This is what prevents a leak: the controller sends {@link
     * UserActor.Stop} when the socket closes, and a stopped actor's timers are
     * cancelled by Pekko automatically. Without it, every closed browser tab
     * would leave an actor pushing into a socket nobody reads.</p>
     */
    @Test
    public void stopsWhenToldTo() {
        TestProbe<String> socket = testKit.createTestProbe();
        ActorRef<UserActor.Command> user =
                testKit.spawn(UserActor.create(socket.getRef(), FAST_TICK));

        assertEquals("connected", socket.receiveMessage());

        user.tell(UserActor.Stop.INSTANCE);

        TestProbe<Void> watcher = testKit.createTestProbe();
        watcher.expectTerminated(user);
    }

    /**
     * The production interval is the three seconds the live page advertises.
     *
     * <p>Guards the two from drifting apart: the page prints
     * {@code TICK_INTERVAL.toSeconds()}, so a change here changes the page
     * text, and this test says what the value is meant to be.</p>
     */
    @Test
    public void productionTickIntervalIsThreeSeconds() {
        assertEquals(3L, UserActor.TICK_INTERVAL.toSeconds());
    }

    /**
     * Reads messages until the wanted one appears or the probe times out.
     *
     * @param socket the probe standing in for the WebSocket
     * @param wanted the exact text being looked for
     * @return {@code true} if it arrived within a bounded number of messages
     */
    private boolean sawMessage(TestProbe<String> socket, String wanted) {
        for (int attempt = 0; attempt < 20; attempt++) {
            if (wanted.equals(socket.receiveMessage())) {
                return true;
            }
        }
        return false;
    }
}

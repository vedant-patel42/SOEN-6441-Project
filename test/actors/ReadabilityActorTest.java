package actors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import models.Post;
import org.apache.pekko.actor.testkit.typed.javadsl.ActorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.BehaviorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.TestInbox;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import services.analysis.ReadabilityAnalyzer;
import services.analysis.ReadabilityScore;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Tests for {@link ReadabilityActor}.
 *
 * <p><strong>These do not re-test the readability formulas.</strong> The
 * Flesch arithmetic, the syllable heuristic, the sentence floor and the
 * join-rather-average decision are covered by the 55 tests in
 * {@code ReadabilityAnalyzerTest} and {@code ReadabilityScoreTest}, and
 * repeating them here would add no information while doubling the cost of
 * changing the formulas.</p>
 *
 * <p>What is tested instead is the part that is new and can therefore be
 * wrong: the <em>mapping</em>. Does a message reach the analyser, does the
 * answer come back in the reply, is the per-post map keyed correctly, is the
 * correlation field preserved, and is a degenerate request answered rather
 * than ignored.</p>
 *
 * <p>Both Testkit styles appear. The asynchronous {@link ActorTestKit} is used
 * for most tests because it exercises real message delivery; the synchronous
 * {@link BehaviorTestKit} is used once to show the mapping holds with no actor
 * system at all.</p>
 *
 * @author Vedant Patel
 */
public class ReadabilityActorTest {

    /** One ActorSystem for the class; starting one per test is wasteful. */
    private static ActorTestKit testKit;

    /** The real analyser. It is a pure function, so no fake is warranted. */
    private final ReadabilityAnalyzer analyzer = new ReadabilityAnalyzer();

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

    /** The overview score for the posts comes back in the reply. */
    @Test
    public void repliesWithAnOverviewScoreForTheGivenPosts() {
        ActorRef<ReadabilityActor.Command> actor =
                testKit.spawn(ReadabilityActor.create(analyzer));
        TestProbe<ReadabilityActor.Result> probe = testKit.createTestProbe();

        actor.tell(new ReadabilityActor.Analyze("java",
                Collections.singletonList(postWith("1", "Java is fun.")),
                probe.getRef()));

        ReadabilityActor.Result result = probe.receiveMessage();

        assertFalse(result.overview.isEmpty());
        assertEquals(3, result.overview.getWords());
        assertEquals(1, result.overview.getSentences());
        assertEquals(4, result.overview.getSyllables());
    }

    /**
     * Every post gets its own score, keyed by status id.
     *
     * <p>Keying by id rather than by position is what lets the rendering side
     * look a score up while iterating posts, and it is why {@code Post.equals}
     * compares ids.</p>
     */
    @Test
    public void repliesWithOneScorePerPostKeyedByStatusId() {
        ActorRef<ReadabilityActor.Command> actor =
                testKit.spawn(ReadabilityActor.create(analyzer));
        TestProbe<ReadabilityActor.Result> probe = testKit.createTestProbe();

        List<Post> posts = Arrays.asList(
                postWith("11", "Java is fun."),
                postWith("22", "The application retrieves posts from Mastodon."));

        actor.tell(new ReadabilityActor.Analyze("java", posts, probe.getRef()));

        ReadabilityActor.Result result = probe.receiveMessage();

        assertEquals(2, result.perPost.size());
        assertEquals(3, result.scoreOf("11").getWords());
        assertEquals(6, result.scoreOf("22").getWords());
    }

    /**
     * The hashtag is echoed back.
     *
     * <p>This is the correlation field. Replies arrive asynchronously, so a
     * caller needs to know which search an answer belongs to before rendering
     * it &mdash; otherwise a late reply for one hashtag can be shown under
     * another.</p>
     */
    @Test
    public void carriesTheHashtagBackForCorrelation() {
        ActorRef<ReadabilityActor.Command> actor =
                testKit.spawn(ReadabilityActor.create(analyzer));
        TestProbe<ReadabilityActor.Result> probe = testKit.createTestProbe();

        actor.tell(new ReadabilityActor.Analyze("python",
                Collections.singletonList(postWith("1", "Python is great.")),
                probe.getRef()));

        assertEquals("python", probe.receiveMessage().hashtag);
    }

    /**
     * Partition: a {@code null} post list is answered, not dropped.
     *
     * <p>A caller blocked on a reply that never came would hang until its ask
     * timed out, so a degenerate request must still produce a
     * {@link ReadabilityActor.Result}.</p>
     */
    @Test
    public void nullPostListIsAnsweredWithEmptyScores() {
        ActorRef<ReadabilityActor.Command> actor =
                testKit.spawn(ReadabilityActor.create(analyzer));
        TestProbe<ReadabilityActor.Result> probe = testKit.createTestProbe();

        actor.tell(new ReadabilityActor.Analyze("java", null, probe.getRef()));

        ReadabilityActor.Result result = probe.receiveMessage();

        assertTrue(result.overview.isEmpty());
        assertEquals(0, result.perPost.size());
    }

    /** Partition: an empty post list, which is the common case on a cold search. */
    @Test
    public void emptyPostListIsAnsweredWithEmptyScores() {
        ActorRef<ReadabilityActor.Command> actor =
                testKit.spawn(ReadabilityActor.create(analyzer));
        TestProbe<ReadabilityActor.Result> probe = testKit.createTestProbe();

        actor.tell(new ReadabilityActor.Analyze("java",
                Collections.emptyList(), probe.getRef()));

        ReadabilityActor.Result result = probe.receiveMessage();

        assertTrue(result.overview.isEmpty());
        assertEquals(0, result.perPost.size());
    }

    /**
     * Partition: a post whose text cannot be scored still appears in the map.
     *
     * <p>A link-only post gets {@link ReadabilityScore#EMPTY}, not absence.
     * The rendering side can then say "not enough text to score" rather than
     * silently omitting the row.</p>
     */
    @Test
    public void postWithNoScorableTextGetsAnEmptyScore() {
        ActorRef<ReadabilityActor.Command> actor =
                testKit.spawn(ReadabilityActor.create(analyzer));
        TestProbe<ReadabilityActor.Result> probe = testKit.createTestProbe();

        actor.tell(new ReadabilityActor.Analyze("java",
                Collections.singletonList(postWith("9", "https://example.com/only")),
                probe.getRef()));

        ReadabilityActor.Result result = probe.receiveMessage();

        assertEquals(1, result.perPost.size());
        assertTrue(result.scoreOf("9").isEmpty());
    }

    /** An unknown id yields EMPTY rather than null, so callers need no check. */
    @Test
    public void scoreOfUnknownIdIsEmptyRatherThanNull() {
        ActorRef<ReadabilityActor.Command> actor =
                testKit.spawn(ReadabilityActor.create(analyzer));
        TestProbe<ReadabilityActor.Result> probe = testKit.createTestProbe();

        actor.tell(new ReadabilityActor.Analyze("java",
                Collections.singletonList(postWith("1", "Java is fun.")),
                probe.getRef()));

        ReadabilityActor.Result result = probe.receiveMessage();

        assertSame(ReadabilityScore.EMPTY, result.scoreOf("does-not-exist"));
    }

    /**
     * The actor serves many requests, and successive ones are independent.
     *
     * <p>Together these pin that the actor is stateless: it stays alive after
     * answering, and the second answer is not influenced by the first. A
     * single shared instance can therefore serve every connected user.</p>
     */
    @Test
    public void remainsAvailableAndTreatsRequestsIndependently() {
        ActorRef<ReadabilityActor.Command> actor =
                testKit.spawn(ReadabilityActor.create(analyzer));
        TestProbe<ReadabilityActor.Result> probe = testKit.createTestProbe();

        actor.tell(new ReadabilityActor.Analyze("java",
                Collections.singletonList(postWith("1", "Java is fun.")),
                probe.getRef()));
        ReadabilityActor.Result first = probe.receiveMessage();

        actor.tell(new ReadabilityActor.Analyze("python",
                Collections.singletonList(postWith("2", "Java is fun.")),
                probe.getRef()));
        ReadabilityActor.Result second = probe.receiveMessage();

        assertEquals("java", first.hashtag);
        assertEquals("python", second.hashtag);
        assertEquals(first.overview.getWords(), second.overview.getWords());
        assertEquals(1, second.perPost.size());
    }

    /**
     * The returned map cannot be modified by the recipient.
     *
     * <p>A message may be delivered to several actors, so a mutable payload
     * would let one recipient corrupt what another sees.</p>
     */
    @Test(expected = UnsupportedOperationException.class)
    public void theReturnedMapIsUnmodifiable() {
        ReadabilityActor.Result result =
                new ReadabilityActor.Result("java", ReadabilityScore.EMPTY,
                        Collections.singletonMap("1", ReadabilityScore.EMPTY));

        result.perPost.put("2", ReadabilityScore.EMPTY);
    }

    /**
     * Synchronous style: the same mapping with no ActorSystem at all.
     *
     * <p>Shown because for a stateless transformer this is the cheaper test —
     * it runs on the calling thread, is fully deterministic, and cannot flake.
     * The asynchronous tests above are still worth having because they prove
     * real delivery works.</p>
     */
    @Test
    public void synchronousTestKitSeesTheReplyWithoutAnActorSystem() {
        BehaviorTestKit<ReadabilityActor.Command> kit =
                BehaviorTestKit.create(ReadabilityActor.create(analyzer));
        TestInbox<ReadabilityActor.Result> inbox = TestInbox.create();

        kit.run(new ReadabilityActor.Analyze("java",
                Collections.singletonList(postWith("1", "Java is fun.")),
                inbox.getRef()));

        ReadabilityActor.Result result = inbox.receiveMessage();

        assertEquals("java", result.hashtag);
        assertEquals(3, result.overview.getWords());
        assertTrue(kit.isAlive());
    }

    /**
     * A null entry in the list is skipped rather than thrown on.
     *
     * <p>Nothing in the application sends a list containing a null today. The
     * guard exists because {@code Analyze} is a public message class that any
     * actor may construct, and an actor that throws is an actor the supervisor
     * has to restart. This test is what makes the guard a decision rather than
     * dead defensive code.</p>
     */
    @Test
    public void skipsNullPostsInTheList() {
        TestProbe<ReadabilityActor.Result> probe = testKit.createTestProbe();
        ActorRef<ReadabilityActor.Command> actor =
                testKit.spawn(ReadabilityActor.create(analyzer));

        actor.tell(new ReadabilityActor.Analyze("java",
                Arrays.asList(postWith("1", "Java is fun."), null),
                probe.getRef()));

        ReadabilityActor.Result result = probe.receiveMessage();

        assertEquals(1, result.perPost.size());
        assertFalse(result.scoreOf("1").isEmpty());
    }

    /**
     * Every field of {@link ReadabilityActor.Result} tolerates null.
     *
     * <p>The three substitutions in the constructor are what let the browser
     * and the templates read a result without a null check anywhere. Each one
     * needs exercising or it is an untested promise.</p>
     */
    @Test
    public void resultSubstitutesSafeValuesForNulls() {
        ReadabilityActor.Result result = new ReadabilityActor.Result(null, null, null);

        assertEquals("", result.hashtag);
        assertTrue(result.overview.isEmpty());
        assertTrue(result.perPost.isEmpty());
        assertTrue(result.scoreOf("anything").isEmpty());
    }
}

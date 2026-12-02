package actors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import models.Post;
import models.Sentiment;
import org.apache.pekko.actor.testkit.typed.javadsl.ActorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.BehaviorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.TestInbox;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import services.analysis.SentimentAnalyzer;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Tests for {@link SentimentActor}.
 *
 * <p>These do not re-test the sentiment rule. The word/emoji/emoticon lists,
 * the 70% threshold, the two-token minimum and the majority-based overall are
 * covered by {@code SentimentAnalyzerTest}. What is tested here is the part
 * that is new: the <em>mapping</em> — does a message reach the analyser, does
 * the answer come back in the reply, is the per-post map keyed correctly, is
 * the correlation hashtag preserved, and is a degenerate request answered
 * rather than ignored.</p>
 *
 * <p>Both Testkit styles appear: the asynchronous {@link ActorTestKit}
 * exercises real message delivery, and one {@link BehaviorTestKit} test shows
 * the mapping holds with no actor system at all.</p>
 *
 * @author Vatsal Raviya
 */
public class SentimentActorTest {

    /** One ActorSystem for the class; starting one per test is wasteful. */
    private static ActorTestKit testKit;

    /** The real analyser; it is a pure function, so no fake is warranted. */
    private final SentimentAnalyzer analyzer = new SentimentAnalyzer();

    /**
     * Starts the shared ActorSystem.
     * @author Vatsal Raviya
     */
    @BeforeClass
    public static void startActorSystem() {
        testKit = ActorTestKit.create();
    }

    /**
     * Shuts the ActorSystem down so the build terminates cleanly.
     * @author Vatsal Raviya
     */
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
     * @author Vatsal Raviya
     */
    private Post postWith(String id, String text) {
        return new Post(id, "someone", "Someone", null, "en",
                text, "https://example.com/" + id, "public");
    }

    /**
     * A clearly happy post yields an overall HAPPY sentiment.
     * @author Vatsal Raviya
     */
    @Test
    public void repliesWithOverallSentiment() {
        ActorRef<SentimentActor.Command> actor = testKit.spawn(SentimentActor.create(analyzer));
        TestProbe<SentimentActor.Result> probe = testKit.createTestProbe();

        actor.tell(new SentimentActor.Analyze("java",
                Collections.singletonList(postWith("1", "happy joy love great")),
                probe.getRef()));

        assertEquals(Sentiment.HAPPY, probe.receiveMessage().overall);
    }

    /**
     * Each post gets its own sentiment, keyed by status id.
     * @author Vatsal Raviya
     */
    @Test
    public void repliesWithOneSentimentPerPostKeyedByStatusId() {
        ActorRef<SentimentActor.Command> actor = testKit.spawn(SentimentActor.create(analyzer));
        TestProbe<SentimentActor.Result> probe = testKit.createTestProbe();

        List<Post> posts = Arrays.asList(
                postWith("11", "happy joy love great"),
                postWith("22", "sad terrible awful hate"));

        actor.tell(new SentimentActor.Analyze("java", posts, probe.getRef()));
        SentimentActor.Result result = probe.receiveMessage();

        assertEquals(2, result.perPost.size());
        assertEquals(Sentiment.HAPPY, result.sentimentOf("11"));
        assertEquals(Sentiment.SAD, result.sentimentOf("22"));
    }

    /**
     * The hashtag is echoed back for correlation.
     * @author Vatsal Raviya
     */
    @Test
    public void carriesTheHashtagBackForCorrelation() {
        ActorRef<SentimentActor.Command> actor = testKit.spawn(SentimentActor.create(analyzer));
        TestProbe<SentimentActor.Result> probe = testKit.createTestProbe();

        actor.tell(new SentimentActor.Analyze("python",
                Collections.singletonList(postWith("1", "great awesome day")),
                probe.getRef()));

        assertEquals("python", probe.receiveMessage().hashtag);
    }

    /**
     * A null post list is answered with a neutral, empty result, not dropped.
     * @author Vatsal Raviya
     */
    @Test
    public void nullPostListIsAnsweredWithNeutral() {
        ActorRef<SentimentActor.Command> actor = testKit.spawn(SentimentActor.create(analyzer));
        TestProbe<SentimentActor.Result> probe = testKit.createTestProbe();

        actor.tell(new SentimentActor.Analyze("java", null, probe.getRef()));
        SentimentActor.Result result = probe.receiveMessage();

        assertEquals(Sentiment.NEUTRAL, result.overall);
        assertEquals(0, result.perPost.size());
    }

    /**
     * An empty post list (the common case on a cold search) is answered neutral.
     * @author Vatsal Raviya
     */
    @Test
    public void emptyPostListIsAnsweredWithNeutral() {
        ActorRef<SentimentActor.Command> actor = testKit.spawn(SentimentActor.create(analyzer));
        TestProbe<SentimentActor.Result> probe = testKit.createTestProbe();

        actor.tell(new SentimentActor.Analyze("java", Collections.emptyList(), probe.getRef()));
        SentimentActor.Result result = probe.receiveMessage();

        assertEquals(Sentiment.NEUTRAL, result.overall);
        assertEquals(0, result.perPost.size());
    }

    /**
     * A null entry inside the post list is skipped, not fatal.
     * @author Vatsal Raviya
     */
    @Test
    public void nullEntryInListIsSkipped() {
        ActorRef<SentimentActor.Command> actor = testKit.spawn(SentimentActor.create(analyzer));
        TestProbe<SentimentActor.Result> probe = testKit.createTestProbe();

        List<Post> posts = Arrays.asList(postWith("1", "happy joy love great"), null);
        actor.tell(new SentimentActor.Analyze("java", posts, probe.getRef()));
        SentimentActor.Result result = probe.receiveMessage();

        assertEquals(1, result.perPost.size());
        assertEquals(Sentiment.HAPPY, result.sentimentOf("1"));
    }

    /**
     * An unknown id yields NEUTRAL rather than null, so callers need no check.
     * @author Vatsal Raviya
     */
    @Test
    public void sentimentOfUnknownIdIsNeutral() {
        ActorRef<SentimentActor.Command> actor = testKit.spawn(SentimentActor.create(analyzer));
        TestProbe<SentimentActor.Result> probe = testKit.createTestProbe();

        actor.tell(new SentimentActor.Analyze("java",
                Collections.singletonList(postWith("1", "happy joy great")),
                probe.getRef()));

        assertSame(Sentiment.NEUTRAL, probe.receiveMessage().sentimentOf("does-not-exist"));
    }

    /**
     * The actor stays alive and treats successive requests independently.
     * @author Vatsal Raviya
     */
    @Test
    public void remainsAvailableAndTreatsRequestsIndependently() {
        ActorRef<SentimentActor.Command> actor = testKit.spawn(SentimentActor.create(analyzer));
        TestProbe<SentimentActor.Result> probe = testKit.createTestProbe();

        actor.tell(new SentimentActor.Analyze("java",
                Collections.singletonList(postWith("1", "sad terrible awful hate")),
                probe.getRef()));
        SentimentActor.Result first = probe.receiveMessage();

        actor.tell(new SentimentActor.Analyze("python",
                Collections.singletonList(postWith("2", "happy joy love great")),
                probe.getRef()));
        SentimentActor.Result second = probe.receiveMessage();

        assertEquals("java", first.hashtag);
        assertEquals(Sentiment.SAD, first.overall);
        assertEquals("python", second.hashtag);
        assertEquals(Sentiment.HAPPY, second.overall);
    }

    /**
     * The Result constructor defaults null arguments to safe empties.
     * @author Vatsal Raviya
     */
    @Test
    public void resultDefaultsForNullArguments() {
        SentimentActor.Result result = new SentimentActor.Result(null, null, null);

        assertEquals("", result.hashtag);
        assertEquals(Sentiment.NEUTRAL, result.overall);
        assertEquals(0, result.perPost.size());
    }

    /**
     * The returned per-post map cannot be modified by the recipient.
     * @author Vatsal Raviya
     */
    @Test(expected = UnsupportedOperationException.class)
    public void theReturnedMapIsUnmodifiable() {
        SentimentActor.Result result = new SentimentActor.Result(
                "java", Sentiment.HAPPY, Collections.singletonMap("1", Sentiment.HAPPY));

        result.perPost.put("2", Sentiment.SAD);
    }

    /**
     * Synchronous style: the same mapping with no ActorSystem at all.
     * @author Vatsal Raviya
     */
    @Test
    public void synchronousTestKitSeesTheReplyWithoutAnActorSystem() {
        BehaviorTestKit<SentimentActor.Command> kit =
                BehaviorTestKit.create(SentimentActor.create(analyzer));
        TestInbox<SentimentActor.Result> inbox = TestInbox.create();

        kit.run(new SentimentActor.Analyze("java",
                Collections.singletonList(postWith("1", "happy joy love great")),
                inbox.getRef()));

        SentimentActor.Result result = inbox.receiveMessage();

        assertEquals("java", result.hashtag);
        assertEquals(Sentiment.HAPPY, result.overall);
        assertTrue(kit.isAlive());
    }
}

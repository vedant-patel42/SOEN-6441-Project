
package actors;

import actors.WordStatsMessages.Command;
import actors.WordStatsMessages.ComputeWordStats;
import actors.WordStatsMessages.WordStatsResult;

import models.Post;
import models.WordStats;

import org.apache.pekko.actor.testkit.typed.javadsl.ActorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class WordStatsActorTest {

    private static ActorTestKit testKit;

    @BeforeClass
    public static void startActorSystem() {
        testKit = ActorTestKit.create();
    }

    @AfterClass
    public static void stopActorSystem() {
        testKit.shutdownTestKit();
    }

    private static Post post(String id, String content) {
        return new Post(
                id,
                "user" + id,
                "User " + id,
                Instant.EPOCH,
                "en",
                content,
                "",
                "public");
    }

    @Test
    public void createRejectsNullAnalyzer() {
        assertThrows(
                NullPointerException.class,
                () -> WordStatsActor.create(null));
    }

    @Test
    public void calculatesWordFrequencies() {

        ActorRef<Command> actor =
                testKit.spawn(WordStatsActor.create(new WordStats()));

        TestProbe<WordStatsResult> probe =
                testKit.createTestProbe(WordStatsResult.class);

        List<Post> posts = List.of(
                post("1", "Java is powerful"),
                post("2", "Java is popular"),
                post("3", "Java programming"));

        actor.tell(new ComputeWordStats(
                "java", posts, probe.getRef()));

        Map<String, Long> expected = Map.of(
                "java", 3L,
                "is", 2L,
                "powerful", 1L,
                "popular", 1L,
                "programming", 1L);

        WordStatsResult result = probe.receiveMessage();

        assertEquals("java", result.hashtag());
        assertEquals(expected, result.frequencies());
    }

    @Test
    public void handlesEmptyPosts() {

        ActorRef<Command> actor =
                testKit.spawn(WordStatsActor.create(new WordStats()));

        TestProbe<WordStatsResult> probe =
                testKit.createTestProbe(WordStatsResult.class);

        actor.tell(new ComputeWordStats(
                "java", List.of(), probe.getRef()));

        WordStatsResult result = probe.receiveMessage();

        assertEquals("java", result.hashtag());
        assertTrue(result.frequencies().isEmpty());
    }

    @Test
    public void handlesNullPosts() {

        ActorRef<Command> actor =
                testKit.spawn(WordStatsActor.create(new WordStats()));

        TestProbe<WordStatsResult> probe =
                testKit.createTestProbe(WordStatsResult.class);

        actor.tell(new ComputeWordStats(
                "java", null, probe.getRef()));

        WordStatsResult result = probe.receiveMessage();

        assertTrue(result.frequencies().isEmpty());
    }

    @Test
    public void handlesMultipleRequests() {

        ActorRef<Command> actor =
                testKit.spawn(WordStatsActor.create(new WordStats()));

        TestProbe<WordStatsResult> probe =
                testKit.createTestProbe(WordStatsResult.class);

        actor.tell(new ComputeWordStats(
                "java",
                List.of(post("1", "Java Java")),
                probe.getRef()));

        actor.tell(new ComputeWordStats(
                "java",
                List.of(
                        post("1", "Java Java"),
                        post("2", "Java Python")),
                probe.getRef()));

        WordStatsResult first = probe.receiveMessage();
        WordStatsResult second = probe.receiveMessage();

        assertEquals(2L, (long) first.frequencies().get("java"));
        assertEquals(3L, (long) second.frequencies().get("java"));
        assertEquals(1L, (long) second.frequencies().get("python"));
    }

    @Test
    public void sendsResultsToCorrectRequester() {

        ActorRef<Command> actor =
                testKit.spawn(WordStatsActor.create(new WordStats()));

        TestProbe<WordStatsResult> first =
                testKit.createTestProbe(WordStatsResult.class);

        TestProbe<WordStatsResult> second =
                testKit.createTestProbe(WordStatsResult.class);

        actor.tell(new ComputeWordStats(
                "java",
                List.of(post("1", "Java Java")),
                first.getRef()));

        actor.tell(new ComputeWordStats(
                "python",
                List.of(post("2", "Python Python Python")),
                second.getRef()));

        assertEquals("java", first.receiveMessage().hashtag());
        assertEquals("python", second.receiveMessage().hashtag());

        first.expectNoMessage();
    }
}

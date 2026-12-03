
package actors;

import actors.WordStatsMessages.ComputeWordStats;
import actors.WordStatsMessages.WordStatsResult;

import models.Post;

import org.apache.pekko.actor.testkit.typed.javadsl.ActorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;
/**
 * @author Ajita Jane Antony Vincent
 */
public class WordStatsMessagesTest {

    private static ActorTestKit testKit;

    @BeforeClass
    public static void startActorSystem() {
        testKit = ActorTestKit.create();
    }

    @AfterClass
    public static void stopActorSystem() {
        testKit.shutdownTestKit();
    }

    private static Post post(String id) {
        return new Post(
                id, "user" + id, "User " + id,
                Instant.EPOCH, "en", "Java is popular",
                "", "public");
    }

    @Test
    public void nullPostsBecomeEmptyList() {

        TestProbe<WordStatsResult> probe =
                testKit.createTestProbe(WordStatsResult.class);

        ComputeWordStats message =
                new ComputeWordStats("java", null, probe.getRef());

        assertTrue(message.posts().isEmpty());
    }

    @Test
    public void postsAreCopied() {

        TestProbe<WordStatsResult> probe =
                testKit.createTestProbe(WordStatsResult.class);

        List<Post> original =
                new ArrayList<>(List.of(post("1")));

        ComputeWordStats message =
                new ComputeWordStats("java", original, probe.getRef());

        original.add(post("2"));

        assertEquals(1, message.posts().size());
    }

    @Test
    public void postsAreUnmodifiable() {

        TestProbe<WordStatsResult> probe =
                testKit.createTestProbe(WordStatsResult.class);

        ComputeWordStats message =
                new ComputeWordStats(
                        "java", List.of(post("1")), probe.getRef());

        assertThrows(
                UnsupportedOperationException.class,
                () -> message.posts().add(post("2")));
    }

    @Test
    public void rejectsNullRequiredFields() {

        TestProbe<WordStatsResult> probe =
                testKit.createTestProbe(WordStatsResult.class);

        assertThrows(
                NullPointerException.class,
                () -> new ComputeWordStats(null, List.of(), probe.getRef()));

        assertThrows(
                NullPointerException.class,
                () -> new ComputeWordStats("java", List.of(), null));

        assertThrows(
                NullPointerException.class,
                () -> new WordStatsResult("java", null));
    }

    @Test
    public void resultMapIsCopiedAndUnmodifiable() {

        Map<String, Long> original =
                new java.util.LinkedHashMap<>();

        original.put("java", 2L);

        WordStatsResult result =
                new WordStatsResult("java", original);

        original.put("python", 3L);

        assertEquals(1, result.frequencies().size());

        assertThrows(
                UnsupportedOperationException.class,
                () -> result.frequencies().put("python", 3L));
    }

    @Test
    public void resultPreservesHashtagAndFrequencies() {

        WordStatsResult result = new WordStatsResult(
                "java",
                Map.of("java", 3L, "programming", 2L));

        assertEquals("java", result.hashtag());
        assertEquals(3L, (long) result.frequencies().get("java"));
        assertEquals(2L, (long) result.frequencies().get("programming"));
    }
}

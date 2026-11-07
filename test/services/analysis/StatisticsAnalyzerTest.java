package services.analysis;

import models.Post;
import models.PostStatistics;
import models.Sentiment;
import org.junit.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;

/**
 * Tests for {@link StatisticsAnalyzer}.
 *
 * <p>The classifier is stubbed with a lambda that reads the sentiment from
 * the post content, so no real sentiment analysis or Mastodon call is
 * involved. Partitions: missing input, only null entries, each sentiment,
 * mixed sentiments, and each kind of classifier failure.</p>
 *
 * @author Om Patel
 */
public class StatisticsAnalyzerTest {

    /**
     * Stub classifier: content "happy" is HAPPY, "sad" is SAD, "boom" throws,
     * "null" returns {@code null}, and anything else is NEUTRAL.
     */
    private static final SentimentClassifier STUB = post -> {
        switch (post.getContentText()) {
            case "happy":
                return Sentiment.HAPPY;
            case "sad":
                return Sentiment.SAD;
            case "boom":
                throw new IllegalStateException("classifier failure");
            case "null":
                return null;
            default:
                return Sentiment.NEUTRAL;
        }
    };

    private final StatisticsAnalyzer analyzer = new StatisticsAnalyzer(STUB);

    /**
     * Builds a post whose content selects the stubbed sentiment.
     *
     * @param content the post content
     * @return a post with that content
     * @author Om Patel
     */
    private static Post post(String content) {
        return new Post("id-" + content, "alice", "Alice", Instant.parse("2026-11-01T10:00:00Z"),
                "en", content, "https://example.org/" + content, "public");
    }

    /**
     * A {@code null} list gives the empty statistics.
     *
     * @author Om Patel
     */
    @Test
    public void nullListGivesEmpty() {
        assertEquals(PostStatistics.empty(), analyzer.analyze(null));
    }

    /**
     * An empty list gives the empty statistics.
     *
     * @author Om Patel
     */
    @Test
    public void emptyListGivesEmpty() {
        assertEquals(PostStatistics.empty(), analyzer.analyze(Collections.emptyList()));
    }

    /**
     * A list containing only {@code null} entries counts nothing.
     *
     * @author Om Patel
     */
    @Test
    public void onlyNullEntriesGiveZeroCounts() {
        assertEquals(new PostStatistics(0, 0, 0, 0, 0),
                analyzer.analyze(Arrays.asList(null, null)));
    }

    /**
     * When every post is positive, all of them are counted as positive.
     *
     * @author Om Patel
     */
    @Test
    public void allPositive() {
        assertEquals(new PostStatistics(3, 3, 0, 0, 0),
                analyzer.analyze(List.of(post("happy"), post("happy"), post("happy"))));
    }

    /**
     * Mixed sentiments are counted exactly per sentiment.
     *
     * @author Om Patel
     */
    @Test
    public void mixedSentimentsAreCountedExactly() {
        List<Post> posts = List.of(
                post("happy"), post("happy"), post("sad"),
                post("plain"), post("plain"), post("plain"));
        assertEquals(new PostStatistics(6, 2, 1, 3, 0), analyzer.analyze(posts));
    }

    /**
     * {@code null} entries between real posts are skipped and not counted.
     *
     * @author Om Patel
     */
    @Test
    public void nullEntriesAreSkipped() {
        assertEquals(new PostStatistics(2, 1, 1, 0, 0),
                analyzer.analyze(Arrays.asList(post("happy"), null, post("sad"))));
    }

    /**
     * A post whose classification throws counts as neutral and as failed,
     * and the other posts are still counted.
     *
     * @author Om Patel
     */
    @Test
    public void classifierExceptionCountsAsNeutralAndFailed() {
        assertEquals(new PostStatistics(3, 1, 1, 1, 1),
                analyzer.analyze(List.of(post("happy"), post("boom"), post("sad"))));
    }

    /**
     * A post for which the classifier returns {@code null} counts as neutral and as failed.
     *
     * @author Om Patel
     */
    @Test
    public void classifierNullCountsAsNeutralAndFailed() {
        assertEquals(new PostStatistics(3, 0, 0, 3, 2),
                analyzer.analyze(List.of(post("null"), post("plain"), post("null"))));
    }

    /**
     * The analyzer cannot be created without a classifier.
     *
     * @author Om Patel
     */
    @Test(expected = NullPointerException.class)
    public void nullClassifierIsRejected() {
        new StatisticsAnalyzer(null);
    }
}

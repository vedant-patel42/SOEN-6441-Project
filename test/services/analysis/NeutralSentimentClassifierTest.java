package services.analysis;

import models.Post;
import models.Sentiment;
import org.junit.Test;

import java.time.Instant;

import static org.junit.Assert.assertEquals;

/**
 * Tests for the placeholder {@link NeutralSentimentClassifier}.
 *
 * @author Om Patel
 */
public class NeutralSentimentClassifierTest {

    /**
     * A post with clearly happy content is still classified as neutral.
     *
     * @author Om Patel
     */
    @Test
    public void classifiesAnyPostAsNeutral() {
        Post post = new Post("1", "alice", "Alice", Instant.parse("2026-11-01T10:00:00Z"),
                "en", "So happy today :-)", "https://example.org/1", "public");
        assertEquals(Sentiment.NEUTRAL, new NeutralSentimentClassifier().classify(post));
    }

    /**
     * A {@code null} post is classified as neutral rather than failing.
     *
     * @author Om Patel
     */
    @Test
    public void classifiesNullAsNeutral() {
        assertEquals(Sentiment.NEUTRAL, new NeutralSentimentClassifier().classify(null));
    }
}

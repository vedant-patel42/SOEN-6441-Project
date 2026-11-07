package models;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

/**
 * Tests for {@link Sentiment}. Each partition is one enum constant.
 *
 * @author Om Patel
 */
public class SentimentTest {

    /**
     * The positive sentiment is shown as a smiling emoticon.
     *
     * @author Om Patel
     */
    @Test
    public void happyHasSmilingEmoticon() {
        assertEquals(":-)", Sentiment.HAPPY.getEmoticon());
    }

    /**
     * The negative sentiment is shown as a frowning emoticon.
     *
     * @author Om Patel
     */
    @Test
    public void sadHasFrowningEmoticon() {
        assertEquals(":-(", Sentiment.SAD.getEmoticon());
    }

    /**
     * The neutral sentiment is shown as a straight-faced emoticon, and the
     * enum contains exactly the three expected constants.
     *
     * @author Om Patel
     */
    @Test
    public void neutralHasStraightEmoticonAndThereAreThreeConstants() {
        assertEquals(":-|", Sentiment.NEUTRAL.getEmoticon());
        assertArrayEquals(
                new Sentiment[]{Sentiment.HAPPY, Sentiment.SAD, Sentiment.NEUTRAL},
                Sentiment.values());
    }
}

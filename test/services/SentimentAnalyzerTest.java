package services;

import models.Sentiment;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;

/**
 * Unit tests for {@link SentimentAnalyzer}.
 *
 * <p>Tests are organised by equivalence class (partition testing): empty or
 * null input, text with no sentiment tokens, clearly happy text, clearly sad
 * text, mixed text above and below the 70% threshold, the exact boundary, and
 * each token kind (word, emoji, emoticon, HTML-wrapped, mixed case). Every test
 * compares against the exact expected {@link Sentiment}, never merely a
 * non-null result, and together they exercise every branch of the analyser.</p>
 *
 * <p>These tests were written with assistance from Claude (Anthropic), using the
 * prompt: "JUnit tests for the sentiment analyser covering the equivalence
 * classes and reaching 100% branch coverage." Reviewed and adapted by the
 * author.</p>
 *
 * @author Vatsal Raviya
 */
public class SentimentAnalyzerTest {

    /** The analyser under test. */
    private final SentimentAnalyzer analyzer = new SentimentAnalyzer();

    /**
     * Builds a one-emoji string from a Unicode code point.
     *
     * @param codePoint the emoji code point
     * @return a string containing just that emoji
     * @author Vatsal Raviya
     */
    private static String emoji(int codePoint) {
        return new String(Character.toChars(codePoint));
    }

    /**
     * Null content is treated as neutral.
     * @author Vatsal Raviya
     */
    @Test
    public void nullContentIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyse(null));
    }

    /**
     * An empty string is neutral.
     * @author Vatsal Raviya
     */
    @Test
    public void emptyContentIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyse(""));
    }

    /**
     * Whitespace-only content is neutral.
     * @author Vatsal Raviya
     */
    @Test
    public void blankContentIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyse("   "));
    }

    /**
     * Text with no happy or sad tokens is neutral.
     * @author Vatsal Raviya
     */
    @Test
    public void noSentimentTokensIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyse("the cat sat on the mat"));
    }

    /**
     * Text made only of happy words is happy.
     * @author Vatsal Raviya
     */
    @Test
    public void onlyHappyWordsIsHappy() {
        assertEquals(Sentiment.HAPPY, analyzer.analyse("happy joy love great"));
    }

    /**
     * Text made only of sad words is sad.
     * @author Vatsal Raviya
     */
    @Test
    public void onlySadWordsIsSad() {
        assertEquals(Sentiment.SAD, analyzer.analyse("sad angry hate terrible"));
    }

    /**
     * Four happy to one sad (80%) is happy.
     * @author Vatsal Raviya
     */
    @Test
    public void mostlyHappyIsHappy() {
        assertEquals(Sentiment.HAPPY,
                analyzer.analyse("happy happy happy happy sad"));
    }

    /**
     * Four sad to one happy (80%) is sad.
     * @author Vatsal Raviya
     */
    @Test
    public void mostlySadIsSad() {
        assertEquals(Sentiment.SAD,
                analyzer.analyse("sad sad sad sad happy"));
    }

    /**
     * Exactly 70% happy does not pass the strict threshold, so it is neutral.
     * @author Vatsal Raviya
     */
    @Test
    public void exactlySeventyPercentIsNeutral() {
        assertEquals(Sentiment.NEUTRAL,
                analyzer.analyse("happy happy happy happy happy happy happy sad sad sad"));
    }

    /**
     * An even split of happy and sad is neutral.
     * @author Vatsal Raviya
     */
    @Test
    public void evenMixIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyse("happy sad"));
    }

    /**
     * A happy emoji makes the text happy.
     * @author Vatsal Raviya
     */
    @Test
    public void happyEmojiIsHappy() {
        assertEquals(Sentiment.HAPPY, analyzer.analyse("what a day " + emoji(0x1F600)));
    }

    /**
     * A sad emoji makes the text sad.
     * @author Vatsal Raviya
     */
    @Test
    public void sadEmojiIsSad() {
        assertEquals(Sentiment.SAD, analyzer.analyse("what a day " + emoji(0x1F622)));
    }

    /**
     * A happy emoticon makes the text happy.
     * @author Vatsal Raviya
     */
    @Test
    public void happyEmoticonIsHappy() {
        assertEquals(Sentiment.HAPPY, analyzer.analyse("nothing to see here :-)"));
    }

    /**
     * A sad emoticon makes the text sad.
     * @author Vatsal Raviya
     */
    @Test
    public void sadEmoticonIsSad() {
        assertEquals(Sentiment.SAD, analyzer.analyse("nothing to see here :-("));
    }

    /**
     * Repeated emoticons are each counted.
     * @author Vatsal Raviya
     */
    @Test
    public void repeatedEmoticonsAreCounted() {
        assertEquals(Sentiment.HAPPY, analyzer.analyse(":-) :-)"));
    }

    /**
     * HTML tags are stripped before analysis and do not affect the result.
     * @author Vatsal Raviya
     */
    @Test
    public void htmlTagsAreStripped() {
        assertEquals(Sentiment.HAPPY, analyzer.analyse("<p>what a <b>great</b> day</p>"));
    }

    /**
     * Matching is case-insensitive for words.
     * @author Vatsal Raviya
     */
    @Test
    public void matchingIsCaseInsensitive() {
        assertEquals(Sentiment.HAPPY, analyzer.analyse("HAPPY GREAT"));
    }

    /**
     * Each sentiment exposes the correct emoticon.
     * @author Vatsal Raviya
     */
    @Test
    public void sentimentEmoticonsAreCorrect() {
        assertEquals(":-)", Sentiment.HAPPY.emoticon());
        assertEquals(":-(", Sentiment.SAD.emoticon());
        assertEquals(":-|", Sentiment.NEUTRAL.emoticon());
    }

    /**
     * A null list has no overall sentiment, so it is neutral.
     * @author Vatsal Raviya
     */
    @Test
    public void overallOfNullListIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyseOverall(null));
    }

    /**
     * An empty list has no overall sentiment, so it is neutral.
     * @author Vatsal Raviya
     */
    @Test
    public void overallOfEmptyListIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyseOverall(Collections.emptyList()));
    }

    /**
     * The overall sentiment pools the text of every post.
     * @author Vatsal Raviya
     */
    @Test
    public void overallPoolsAllPosts() {
        List<String> contents = Arrays.asList("happy joy", "great awesome day");
        assertEquals(Sentiment.HAPPY, analyzer.analyseOverall(contents));
    }

    /**
     * Null entries in the list are ignored when pooling text.
     * @author Vatsal Raviya
     */
    @Test
    public void overallIgnoresNullEntries() {
        List<String> contents = Arrays.asList("sad terrible awful", null);
        assertEquals(Sentiment.SAD, analyzer.analyseOverall(contents));
    }
}

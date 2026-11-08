package services.analysis;

import models.Post;
import models.Sentiment;
import org.junit.Test;

import java.time.Instant;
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
 * each token kind (word, emoji, emoticon, HTML-wrapped, mixed case). They also
 * cover {@code classify(Post)} (including a null post) and
 * {@code overallSentiment(List)}. Every test compares against the exact
 * expected {@link Sentiment}, never merely a non-null result, and together they
 * exercise every branch of the analyser.</p>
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
     * Builds a post whose content is the given text.
     *
     * @param content the post content
     * @return a post carrying that content
     * @author Vatsal Raviya
     */
    private static Post postWith(String content) {
        return new Post("1", "user", "User", Instant.EPOCH, "en", content,
                "https://example.test/1", "public");
    }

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

    /** Null text is neutral. @author Vatsal Raviya */
    @Test
    public void nullTextIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyse(null));
    }

    /** Empty text is neutral. @author Vatsal Raviya */
    @Test
    public void emptyTextIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyse(""));
    }

    /** Whitespace-only text is neutral. @author Vatsal Raviya */
    @Test
    public void blankTextIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyse("   "));
    }

    /** Text with no sentiment tokens is neutral. @author Vatsal Raviya */
    @Test
    public void noSentimentTokensIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyse("the cat sat on the mat"));
    }

    /** Only happy words -> happy. @author Vatsal Raviya */
    @Test
    public void onlyHappyWordsIsHappy() {
        assertEquals(Sentiment.HAPPY, analyzer.analyse("happy joy love great"));
    }

    /** Only sad words -> sad. @author Vatsal Raviya */
    @Test
    public void onlySadWordsIsSad() {
        assertEquals(Sentiment.SAD, analyzer.analyse("sad angry hate terrible"));
    }

    /** 4 happy to 1 sad (80%) -> happy. @author Vatsal Raviya */
    @Test
    public void mostlyHappyIsHappy() {
        assertEquals(Sentiment.HAPPY, analyzer.analyse("happy happy happy happy sad"));
    }

    /** 4 sad to 1 happy (80%) -> sad. @author Vatsal Raviya */
    @Test
    public void mostlySadIsSad() {
        assertEquals(Sentiment.SAD, analyzer.analyse("sad sad sad sad happy"));
    }

    /** Exactly 70% happy is below the strict threshold -> neutral. @author Vatsal Raviya */
    @Test
    public void exactlySeventyPercentIsNeutral() {
        assertEquals(Sentiment.NEUTRAL,
                analyzer.analyse("happy happy happy happy happy happy happy sad sad sad"));
    }

    /** Even split -> neutral. @author Vatsal Raviya */
    @Test
    public void evenMixIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyse("happy sad"));
    }

    /** A happy emoji -> happy. @author Vatsal Raviya */
    @Test
    public void happyEmojiIsHappy() {
        assertEquals(Sentiment.HAPPY, analyzer.analyse("what a day " + emoji(0x1F600)));
    }

    /** A sad emoji -> sad. @author Vatsal Raviya */
    @Test
    public void sadEmojiIsSad() {
        assertEquals(Sentiment.SAD, analyzer.analyse("what a day " + emoji(0x1F622)));
    }

    /** A happy emoticon -> happy. @author Vatsal Raviya */
    @Test
    public void happyEmoticonIsHappy() {
        assertEquals(Sentiment.HAPPY, analyzer.analyse("nothing to see here :-)"));
    }

    /** A sad emoticon -> sad. @author Vatsal Raviya */
    @Test
    public void sadEmoticonIsSad() {
        assertEquals(Sentiment.SAD, analyzer.analyse("nothing to see here :-("));
    }

    /** Repeated emoticons are each counted. @author Vatsal Raviya */
    @Test
    public void repeatedEmoticonsAreCounted() {
        assertEquals(Sentiment.HAPPY, analyzer.analyse(":-) :-)"));
    }

    /** HTML tags are stripped before analysis. @author Vatsal Raviya */
    @Test
    public void htmlTagsAreStripped() {
        assertEquals(Sentiment.HAPPY, analyzer.analyse("<p>what a <b>great</b> day</p>"));
    }

    /** Word matching is case-insensitive. @author Vatsal Raviya */
    @Test
    public void matchingIsCaseInsensitive() {
        assertEquals(Sentiment.HAPPY, analyzer.analyse("HAPPY GREAT"));
    }

    /** A null post classifies as neutral. @author Vatsal Raviya */
    @Test
    public void classifyNullPostIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.classify(null));
    }

    /** classify uses the post's content. @author Vatsal Raviya */
    @Test
    public void classifyHappyPostIsHappy() {
        assertEquals(Sentiment.HAPPY, analyzer.classify(postWith("great love awesome")));
    }

    /** classify on a sad post is sad. @author Vatsal Raviya */
    @Test
    public void classifySadPostIsSad() {
        assertEquals(Sentiment.SAD, analyzer.classify(postWith("terrible awful hate")));
    }

    /** Overall of a null list is neutral. @author Vatsal Raviya */
    @Test
    public void overallOfNullListIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.overallSentiment(null));
    }

    /** Overall of an empty list is neutral. @author Vatsal Raviya */
    @Test
    public void overallOfEmptyListIsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.overallSentiment(Collections.emptyList()));
    }

    /** Overall pools the text of every post. @author Vatsal Raviya */
    @Test
    public void overallPoolsAllPosts() {
        List<Post> posts = Arrays.asList(postWith("happy joy"), postWith("great awesome day"));
        assertEquals(Sentiment.HAPPY, analyzer.overallSentiment(posts));
    }

    /** Null entries in the list are ignored. @author Vatsal Raviya */
    @Test
    public void overallIgnoresNullEntries() {
        List<Post> posts = Arrays.asList(postWith("sad terrible awful"), null);
        assertEquals(Sentiment.SAD, analyzer.overallSentiment(posts));
    }
}

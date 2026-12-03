package services.analysis;

import models.Post;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;
import static org.junit.Assert.assertFalse;

/**
 * Unit tests for {@link ReadabilityAnalyzer}.
 *
 * @author Vedant Patel
 */
public class ReadabilityAnalyzerTest {

    private static final double DELTA = 0.001;
    private ReadabilityAnalyzer analyzer;

    @Before
    public void setUp() {
        analyzer = new ReadabilityAnalyzer();
    }

    /**
     * Builds a post carrying the given text, for the post-level methods.
     *
     * @param id   Mastodon status id
     * @param text plain-text content
     * @return a post with that id and content
     */
    private Post postWith(String id, String text) {
        return new Post(id, "someone", "Someone", null, "en", text, "url", "public");
    }

    // ---------------------------------------------------------------------
    // Formula correctness, against values computed by hand
    // ---------------------------------------------------------------------

    /**
     * Reference case one: {@code "The cat sat on the mat."}
     *
     */
    @Test
    public void matchesHandComputedScoresForSingleSentence() {
        ReadabilityScore score = analyzer.analyze("The cat sat on the mat.");

        assertEquals(6, score.getWords());
        assertEquals(1, score.getSentences());
        assertEquals(6, score.getSyllables());
        assertEquals(116.145, score.getReadingEase(), DELTA);
        assertEquals(-1.450, score.getGradeLevel(), DELTA);
    }

    /**
     * Reference case two: {@code "Java is fun. Streams are powerful."}
     *
     */
    @Test
    public void matchesHandComputedScoresForTwoSentences() {
        ReadabilityScore score = analyzer.analyze("Java is fun. Streams are powerful.");

        assertEquals(6, score.getWords());
        assertEquals(2, score.getSentences());
        assertEquals(9, score.getSyllables());
        assertEquals(76.890, score.getReadingEase(), DELTA);
        assertEquals(3.280, score.getGradeLevel(), DELTA);
    }

    // ---------------------------------------------------------------------
    // Unusable input
    // ---------------------------------------------------------------------

    /** Partition: null text. First operand of the null-or-blank check. */
    @Test
    public void nullTextIsUnscoreable() {
        ReadabilityScore score = analyzer.analyze(null);

        assertTrue(score.isEmpty());
        assertEquals(0, score.getWords());
    }

    /** Partition: whitespace-only text. Second operand of the same check. */
    @Test
    public void blankTextIsUnscoreable() {
        assertTrue(analyzer.analyze("   \n\t ").isEmpty());
    }

    /**
     * Partition: text that is entirely non-prose, so nothing survives
     * stripping. Reaches the branch where the stripped text is blank.
     */
    @Test
    public void textOfOnlyAUrlIsUnscoreable() {
        assertTrue(analyzer.analyze("https://example.com/a/very/long/path").isEmpty());
    }

    /** Partition: mentions only, including the user@host form. */
    @Test
    public void textOfOnlyMentionsIsUnscoreable() {
        assertTrue(analyzer.analyze("@someone @other@instance.social").isEmpty());
    }

    /** Partition: a bare domain, matched by the www alternative of the pattern. */
    @Test
    public void textOfOnlyABareDomainIsUnscoreable() {
        assertTrue(analyzer.analyze("www.example.com").isEmpty());
    }

    /**
     * Partition: text that survives stripping but yields no words, because
     * every token lacks a letter or digit. Reaches the empty-word-list branch,
     * which the blank-text cases never reach.
     */
    @Test
    public void textOfOnlyEmojiAndPunctuationIsUnscoreable() {
        assertTrue(analyzer.analyze(":-) :-( ... !!!").isEmpty());
    }

    // ---------------------------------------------------------------------
    // Sentence counting
    // ---------------------------------------------------------------------

    /**
     * Partition: no terminating punctuation at all, very common on Mastodon.
     * Must count as one sentence rather than zero, which would divide by zero.
     */
    @Test
    public void textWithNoTerminatorCountsAsOneSentence() {
        assertEquals(1, analyzer.analyze("hello world").getSentences());
    }

    /** Partition: a single terminator. */
    @Test
    public void singleTerminatorCountsAsOneSentence() {
        assertEquals(1, analyzer.analyze("Hello world.").getSentences());
    }

    /** Partition: several separate terminators, including ! and ?. */
    @Test
    public void severalTerminatorsCountSeparately() {
        assertEquals(3, analyzer.analyze("One. Two! Three?").getSentences());
    }

    /** Partition: a run of terminators - an ellipsis is one boundary, not three. */
    @Test
    public void ellipsisCountsAsOneSentence() {
        assertEquals(1, analyzer.analyze("wait... what").getSentences());
    }

    /** Partition: a mixed run of terminators also counts once. */
    @Test
    public void mixedTerminatorRunCountsAsOneSentence() {
        assertEquals(1, analyzer.analyze("really?! yes").getSentences());
    }

    // ---------------------------------------------------------------------
    // Syllable heuristic, partitioned by decision point
    // ---------------------------------------------------------------------

    /**
     * Asserts the syllable count for a single word.
     *
     * @param word     the word to count
     * @param expected the hand-counted number of syllables
     */
    private void assertSyllables(String word, int expected) {
        assertEquals("syllables in \"" + word + "\"",
                expected, analyzer.analyze(word).getSyllables());
    }

    /** Partition: the one-syllable floor, where dropping a silent 'e' would leave zero. */
    @Test
    public void countsTheAsOneSyllable() {
        assertSyllables("the", 1);
    }

    /** Partition: a silent trailing 'e' that must be dropped. */
    @Test
    public void dropsSilentTrailingE() {
        assertSyllables("code", 1);
        assertSyllables("software", 2);
    }

    /** Partition: an "le" ending, where the 'e' carries the final syllable. */
    @Test
    public void keepsSyllableForLeEnding() {
        assertSyllables("simple", 2);
        assertSyllables("people", 2);
    }

    /** Partition: several separated vowel groups, with no trailing 'e'. */
    @Test
    public void countsSeparatedVowelGroups() {
        assertSyllables("engineering", 4);
        assertSyllables("readability", 5);
        assertSyllables("analysis", 4);
        assertSyllables("university", 5);
        assertSyllables("Mastodon", 3);
    }

    /** Partition: a long run of adjacent vowels counts once. */
    @Test
    public void countsAdjacentVowelRunOnce() {
        assertSyllables("queue", 1);
    }

    /** Partition: a word with a single vowel group and no trailing 'e'. */
    @Test
    public void countsSingleVowelGroupWord() {
        assertSyllables("strength", 1);
    }

    /**
     * Partition: a word whose only vowel is 'y'. The heuristic treats 'y' as a
     * vowel, which is what keeps this from returning zero before the floor
     * applies.
     */
    @Test
    public void treatsYAsAVowel() {
        assertSyllables("rhythm", 1);
    }

    /** Partition: capitals must not change the count. */
    @Test
    public void ignoresCaseWhenCountingSyllables() {
        assertEquals(analyzer.analyze("concordia").getSyllables(),
                analyzer.analyze("CONCORDIA").getSyllables());
        assertSyllables("Concordia", 3);
    }


    // ---------------------------------------------------------------------
    // Exclusion of non-prose from the counts
    // ---------------------------------------------------------------------

    /**
     * A URL inside otherwise ordinary prose must not affect any count.
     *
     * <p>This is the behaviour that makes the scores meaningful on real
     * Mastodon data: a link counts as one word carrying a dozen or more
     * syllables, which would push syllables-per-word far outside the range
     * English prose produces.</p>
     */
    @Test
    public void urlDoesNotAffectCounts() {
        ReadabilityScore withUrl = analyzer.analyze(
                "Java is fun. Read https://example.com/jobs/llm-java-developer-20442 now.");
        ReadabilityScore withoutUrl = analyzer.analyze("Java is fun. Read now.");

        assertEquals(withoutUrl.getWords(), withUrl.getWords());
        assertEquals(withoutUrl.getSyllables(), withUrl.getSyllables());
        assertEquals(withoutUrl.getReadingEase(), withUrl.getReadingEase(), DELTA);
        assertEquals(withoutUrl.getGradeLevel(), withUrl.getGradeLevel(), DELTA);
    }

    /** A mention inside ordinary prose must not affect any count either. */
    @Test
    public void mentionDoesNotAffectCounts() {
        ReadabilityScore withMention = analyzer.analyze("Thanks @someone for the help.");
        ReadabilityScore withoutMention = analyzer.analyze("Thanks for the help.");

        assertEquals(withoutMention.getWords(), withMention.getWords());
        assertEquals(withoutMention.getSyllables(), withMention.getSyllables());
    }

    // ---------------------------------------------------------------------
    // Post-level and overview methods
    // ---------------------------------------------------------------------

    /** Partition: a null post must not throw. */
    @Test
    public void nullPostIsUnscoreable() {
        assertTrue(analyzer.analyzePost(null).isEmpty());
    }

    /** Partition: a post carrying ordinary prose is scored from its content. */
    @Test
    public void scoresPostContent() {
        ReadabilityScore score = analyzer.analyzePost(postWith("1", "The cat sat on the mat."));

        assertEquals(6, score.getWords());
        assertEquals(116.145, score.getReadingEase(), DELTA);
    }

    /** Partition: a post whose content is empty, as a boosted post can be. */
    @Test
    public void postWithEmptyContentIsUnscoreable() {
        assertTrue(analyzer.analyzePost(postWith("1", "")).isEmpty());
    }

    /** Partition: a null list must not throw. */
    @Test
    public void nullOverviewIsUnscoreable() {
        assertTrue(analyzer.analyzeOverview(null).isEmpty());
    }

    /** Partition: an empty list, the second operand of the guard. */
    @Test
    public void emptyOverviewIsUnscoreable() {
        assertTrue(analyzer.analyzeOverview(Collections.emptyList()).isEmpty());
    }

    /**
     * The overview joins the posts and scores the combined text.
     *
     * <p>Hand-computed: the two posts together give the same 6 words, 2
     * sentences and 9 syllables as the single string in
     * {@link #matchesHandComputedScoresForTwoSentences()}.</p>
     */
    @Test
    public void overviewScoresCombinedText() {
        List<Post> posts = Arrays.asList(
                postWith("1", "Java is fun."),
                postWith("2", "Streams are powerful."));

        ReadabilityScore score = analyzer.analyzeOverview(posts);

        assertEquals(6, score.getWords());
        assertEquals(2, score.getSentences());
        assertEquals(9, score.getSyllables());
        assertEquals(76.890, score.getReadingEase(), DELTA);
    }

    /**
     * Partition: a list containing a post with blank content. Reaches the
     * false branch of the blank filter in the joining stream, which a list of
     * wholly non-blank posts never reaches.
     */
    @Test
    public void overviewSkipsBlankPosts() {
        List<Post> posts = Arrays.asList(
                postWith("1", "Java is fun."),
                postWith("2", ""),
                postWith("3", "Streams are powerful."));

        ReadabilityScore score = analyzer.analyzeOverview(posts);

        assertEquals(6, score.getWords());
        assertEquals(9, score.getSyllables());
    }

    /** A list whose every post is blank yields no score at all. */
    @Test
    public void overviewOfOnlyBlankPostsIsUnscoreable() {
        List<Post> posts = Arrays.asList(postWith("1", ""), postWith("2", "   "));

        assertTrue(analyzer.analyzeOverview(posts).isEmpty());
    }

    /**
     * The overview is the score of the joined text, not the mean of the
     * individual scores.
     *
     * <p>The Flesch measures are defined over aggregate counts, and the mean of
     * a set of ratios is not the ratio of the sums. This test documents the
     * distinction and would fail if the implementation were changed to average
     * per-post scores.</p>
     */
    @Test
    public void overviewIsNotTheMeanOfIndividualScores() {
        Post simple = postWith("1", "Java is fun.");
        Post dense = postWith("2",
                "Comprehensive architectural documentation necessitates considerable deliberation.");

        double mean = (analyzer.analyzePost(simple).getReadingEase()
                + analyzer.analyzePost(dense).getReadingEase()) / 2.0;
        double overview = analyzer.analyzeOverview(Arrays.asList(simple, dense)).getReadingEase();

        assertNotEquals(mean, overview, 0.01);
    }

    /** A single-post overview scores exactly as that post does on its own. */
    @Test
    public void overviewOfOnePostEqualsThatPostsScore() {
        Post post = postWith("1", "The cat sat on the mat.");

        ReadabilityScore single = analyzer.analyzePost(post);
        ReadabilityScore overview = analyzer.analyzeOverview(Collections.singletonList(post));

        assertEquals(single.getWords(), overview.getWords());
        assertEquals(single.getReadingEase(), overview.getReadingEase(), DELTA);
        assertFalse(overview.isEmpty());
    }

    @Test
    public void digitsOnlyWordCountsAsOneSyllable() {
        ReadabilityScore score = analyzer.analyze("Java 2026 release.");
        assertEquals(3, score.getWords());
        assertEquals(5, score.getSyllables());     // java 2 + "2026" 1 + release 2
    }

    @Test
    public void nonLatinScriptWordCountsAsOneSyllable() {
        ReadabilityScore score = analyzer.analyze("Привет мир");
        assertEquals(2, score.getWords());
        assertEquals(2, score.getSyllables());     // one each, via the floor
    }

    /**
     * A null entry in the list is skipped rather than throwing.
     *
     * <p>Delivery 1 guarded {@code analyzePost(null)} but not the overview, so
     * a list containing a null scored every post and then failed on the join.
     * Found by the Delivery 2 actor test that sends exactly such a list, and
     * fixed here rather than in the actor so that every caller benefits and so
     * that this class matches {@code SentimentAnalyzer.overallSentiment} and
     * {@code StatisticsAnalyzer}, which both already tolerate nulls.</p>
     */
    @Test
    public void overviewSkipsNullPostsInTheList() {
        Post post = postWith("1", "The cat sat on the mat.");

        ReadabilityScore withNull = analyzer.analyzeOverview(Arrays.asList(post, null));
        ReadabilityScore withoutNull =
                analyzer.analyzeOverview(Collections.singletonList(post));

        assertEquals(withoutNull.getWords(), withNull.getWords());
        assertEquals(withoutNull.getReadingEase(), withNull.getReadingEase(), DELTA);
        assertFalse(withNull.isEmpty());
    }

    /** Boundary: a list of nothing but nulls scores as empty, not as a crash. */
    @Test
    public void overviewOfOnlyNullsIsEmpty() {
        assertTrue(analyzer.analyzeOverview(Arrays.asList(null, null)).isEmpty());
    }
}

package services.analysis;

import org.junit.Test;

import static org.junit.Assert.*;
import static org.junit.Assert.assertEquals;

/**
 * Unit tests for {@link ReadabilityScore}.
 *
 * @author Vedant Patel
 */
public class ReadabilityScoreTest {

    /** Tolerance for comparing doubles, which are not exactly representable. */
    private static final double DELTA = 0.0001;

    /**
     *
     * @param readingEase the Reading Ease value to test the label for
     * @return a non-empty score carrying that Reading Ease
     */
    private ReadabilityScore withEase(double readingEase) {
        return new ReadabilityScore(10, 2, 15, readingEase, 5.0);
    }

    /** The constructor must store every value it is given, unchanged. */
    @Test
    public void constructorStoresAllFields() {
        ReadabilityScore score = new ReadabilityScore(100, 8, 150, 62.5, 8.25);

        assertEquals(100, score.getWords());
        assertEquals(8, score.getSentences());
        assertEquals(150, score.getSyllables());
        assertEquals(62.5, score.getReadingEase(), DELTA);
        assertEquals(8.25, score.getGradeLevel(), DELTA);
    }

    /** The shared EMPTY constant must carry zeroes throughout. */
    @Test
    public void emptyConstantIsAllZeroes() {
        assertEquals(0, ReadabilityScore.EMPTY.getWords());
        assertEquals(0, ReadabilityScore.EMPTY.getSentences());
        assertEquals(0, ReadabilityScore.EMPTY.getSyllables());
        assertEquals(0.0, ReadabilityScore.EMPTY.getReadingEase(), DELTA);
        assertEquals(0.0, ReadabilityScore.EMPTY.getGradeLevel(), DELTA);
        assertTrue(ReadabilityScore.EMPTY.isEmpty());
    }

    /**
     * Partition for {@code isEmpty}: zero words, the first operand of the
     * {@code ||} being true.
     */
    @Test
    public void isEmptyWhenNoWords() {
        assertTrue(new ReadabilityScore(0, 3, 0, 0.0, 0.0).isEmpty());
    }

    /**
     * Partition for {@code isEmpty}: words present but no sentences, so the
     * first operand is false and the second is true. This is the branch a test
     * using only the EMPTY constant would never reach.
     */
    @Test
    public void isEmptyWhenNoSentences() {
        assertTrue(new ReadabilityScore(5, 0, 7, 0.0, 0.0).isEmpty());
    }

    /** Partition for {@code isEmpty}: both counts present, so neither operand is true. */
    @Test
    public void isNotEmptyWhenWordsAndSentencesPresent() {
        assertFalse(new ReadabilityScore(5, 1, 7, 80.0, 3.0).isEmpty());
    }

    /** Rounding must go to one decimal place, rounding a half upwards. */
    @Test
    public void roundsReadingEaseUpwards() {
        assertEquals(62.6, new ReadabilityScore(1, 1, 1, 62.55, 0.0)
                .getReadingEaseRounded(), DELTA);
    }

    /** Rounding must discard the third decimal rather than carrying it. */
    @Test
    public void roundsReadingEaseDownwards() {
        assertEquals(62.5, new ReadabilityScore(1, 1, 1, 62.54, 0.0)
                .getReadingEaseRounded(), DELTA);
    }

    /**
     * A negative Grade Level is legitimate - a very short, very simple sentence
     * produces one - and must survive rounding rather than being clamped.
     *
     * <p>The expected value documents a deliberate asymmetry.
     * {@link Math#round(double)} rounds a half towards positive infinity, not
     * away from zero, so {@code Math.round(-14.5)} is {@code -14} and
     * {@code -1.45} therefore rounds to {@code -1.4} while {@code 1.45} rounds
     * to {@code 1.5}. The difference is a tenth of a grade in a display value,
     * which is immaterial, and matching Java's own rounding is simpler than
     * reimplementing it. This test exists so that the behaviour is recorded
     * rather than discovered.</p>
     */
    @Test
    public void roundsNegativeGradeLevelTowardsPositiveInfinity() {
        assertEquals(-1.4, new ReadabilityScore(1, 1, 1, 0.0, -1.45)
                .getGradeLevelRounded(), DELTA);
    }

    /** A negative Grade Level that is not a half rounds normally. */
    @Test
    public void roundsNegativeGradeLevelAwayFromHalf() {
        assertEquals(-1.5, new ReadabilityScore(1, 1, 1, 0.0, -1.46)
                .getGradeLevelRounded(), DELTA);
    }

    /** A Reading Ease above 100 is legitimate and must not be clamped. */
    @Test
    public void doesNotClampReadingEaseAboveOneHundred() {
        assertEquals(116.145, withEase(116.145).getReadingEase(), DELTA);
    }

    /** A negative Reading Ease is legitimate and must not be clamped. */
    @Test
    public void doesNotClampNegativeReadingEase() {
        assertEquals(-208.15, withEase(-208.15).getReadingEase(), DELTA);
    }

    /** An unscoreable score reports the explanatory label, not a band. */
    @Test
    public void labelForEmptyScore() {
        assertEquals("not enough text to score", ReadabilityScore.EMPTY.getReadingEaseLabel());
    }

    /** Band partition: 90 and above. Includes the exact boundary. */
    @Test
    public void labelVeryEasy() {
        assertEquals("very easy", withEase(95.0).getReadingEaseLabel());
        assertEquals("very easy", withEase(90.0).getReadingEaseLabel());
    }

    /** Band partition: 80 to just under 90. Includes both boundaries. */
    @Test
    public void labelEasy() {
        assertEquals("easy", withEase(89.9).getReadingEaseLabel());
        assertEquals("easy", withEase(80.0).getReadingEaseLabel());
    }

    /** Band partition: 70 to just under 80. */
    @Test
    public void labelFairlyEasy() {
        assertEquals("fairly easy", withEase(79.9).getReadingEaseLabel());
        assertEquals("fairly easy", withEase(70.0).getReadingEaseLabel());
    }

    /** Band partition: 60 to just under 70 - standard English prose. */
    @Test
    public void labelStandard() {
        assertEquals("standard", withEase(69.9).getReadingEaseLabel());
        assertEquals("standard", withEase(60.0).getReadingEaseLabel());
    }

    /** Band partition: 50 to just under 60. */
    @Test
    public void labelFairlyDifficult() {
        assertEquals("fairly difficult", withEase(59.9).getReadingEaseLabel());
        assertEquals("fairly difficult", withEase(50.0).getReadingEaseLabel());
    }

    /** Band partition: 30 to just under 50. */
    @Test
    public void labelDifficult() {
        assertEquals("difficult", withEase(49.9).getReadingEaseLabel());
        assertEquals("difficult", withEase(30.0).getReadingEaseLabel());
    }

    /** Band partition: below 30, including negative values. */
    @Test
    public void labelVeryConfusing() {
        assertEquals("very confusing", withEase(29.9).getReadingEaseLabel());
        assertEquals("very confusing", withEase(-208.15).getReadingEaseLabel());
    }

    /** toString must report the counts and the rounded scores, for diagnostics. */
    @Test
    public void toStringReportsCountsAndRoundedScores() {
        String text = new ReadabilityScore(6, 2, 9, 76.89, 3.28).toString();

        assertEquals("ReadabilityScore{words=6, sentences=2, syllables=9, "
                + "readingEase=76.9, gradeLevel=3.3}", text);
    }
}

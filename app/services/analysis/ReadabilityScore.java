package services.analysis;

/**
 * The readability of a piece of text: its Flesch Reading Ease score, its
 * Flesch-Kincaid Grade Level, and the three counts both were derived from.
 *
 * @author Vedant Patel
 */
public class ReadabilityScore {

    public static final ReadabilityScore EMPTY = new ReadabilityScore(0, 0, 0, 0.0, 0.0);
    private final int words;
    private final int sentences;
    private final int syllables;
    private final double readingEase;
    private final double gradeLevel;

    public ReadabilityScore(int words, int sentences, int syllables,
                            double readingEase, double gradeLevel) {
        this.words = words;
        this.sentences = sentences;
        this.syllables = syllables;
        this.readingEase = readingEase;
        this.gradeLevel = gradeLevel;
    }

    public int getWords() {
        return words;
    }

    public int getSentences() {
        return sentences;
    }

    public int getSyllables() {
        return syllables;
    }

    public double getReadingEase() {
        return readingEase;
    }

    public double getGradeLevel() {
        return gradeLevel;
    }

    public double getReadingEaseRounded() {
        return Math.round(readingEase * 10.0) / 10.0;
    }

    public double getGradeLevelRounded() {
        return Math.round(gradeLevel * 10.0) / 10.0;
    }

    public boolean isEmpty() {
        return words == 0 || sentences == 0;
    }

    public String getReadingEaseLabel() {
        if (isEmpty()) {
            return "not enough text to score";
        }
        if (readingEase >= 90.0) {
            return "very easy";
        }
        if (readingEase >= 80.0) {
            return "easy";
        }
        if (readingEase >= 70.0) {
            return "fairly easy";
        }
        if (readingEase >= 60.0) {
            return "standard";
        }
        if (readingEase >= 50.0) {
            return "fairly difficult";
        }
        if (readingEase >= 30.0) {
            return "difficult";
        }
        return "very confusing";
    }

    @Override
    public String toString() {
        return "ReadabilityScore{words=" + words
                + ", sentences=" + sentences
                + ", syllables=" + syllables
                + ", readingEase=" + getReadingEaseRounded()
                + ", gradeLevel=" + getGradeLevelRounded() + "}";
    }
}

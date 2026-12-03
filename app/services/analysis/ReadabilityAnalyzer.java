package services.analysis;

import models.Post;

import javax.inject.Singleton;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Computes the readability of post text.
 *
 * <p>Individual part: <strong>post readability</strong> (section 4.3). Two
 * standard measures are produced, both defined over the same three counts:</p>
 *
 * <pre>
 *   Flesch Reading Ease  = 206.835 - 1.015 * (words / sentences)
 *                                  -  84.6 * (syllables / words)
 *
 *   Flesch-Kincaid Grade =   0.39  * (words / sentences)
 *                          + 11.8  * (syllables / words)
 *                          - 15.59
 * </pre>
 *
 * @author Vedant Patel
 */

@Singleton
public class ReadabilityAnalyzer {
    private static final Pattern SENTENCE_TERMINATORS = Pattern.compile("[.!?]+");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern CONTAINS_ALPHANUMERIC = Pattern.compile(".*[\\p{L}\\p{N}].*");
    private static final Pattern NON_LETTERS = Pattern.compile("[^a-z]");
    private static final String VOWELS = "aeiouy";
    private static final Pattern NON_PROSE = Pattern.compile(
            "(https?://\\S+)|(www\\.\\S+)|(@[\\p{L}\\p{N}_.]+(@[\\p{L}\\p{N}_.]+)?)");

    public ReadabilityScore analyze(String text) {
        if (text == null || text.isBlank()) {
            return ReadabilityScore.EMPTY;
        }

        String prose = stripNonProse(text);
        if (prose.isBlank()) {
            return ReadabilityScore.EMPTY;
        }

        List<String> words = words(prose);
        if (words.isEmpty()) {
            return ReadabilityScore.EMPTY;
        }

        int wordCount = words.size();
        int sentenceCount = countSentences(prose);
        int syllableCount = words.stream()
                .mapToInt(ReadabilityAnalyzer::countSyllables)
                .sum();

        double wordsPerSentence = (double) wordCount / sentenceCount;
        double syllablesPerWord = (double) syllableCount / wordCount;

        double readingEase = 206.835 - (1.015 * wordsPerSentence) - (84.6 * syllablesPerWord);
        double gradeLevel = (0.39 * wordsPerSentence) + (11.8 * syllablesPerWord) - 15.59;

        return new ReadabilityScore(
                wordCount, sentenceCount, syllableCount, readingEase, gradeLevel);
    }

    public ReadabilityScore analyzePost(Post post) {
        if (post == null) {
            return ReadabilityScore.EMPTY;
        }
        return analyze(post.getContentText());
    }

    public ReadabilityScore analyzeOverview(List<Post> posts) {
        if (posts == null || posts.isEmpty()) {
            return ReadabilityScore.EMPTY;
        }

        String combined = posts.stream()
                .filter(Objects::nonNull)
                .map(Post::getContentText)
                .filter(text -> !text.isBlank())
                .collect(Collectors.joining(" "));

        return analyze(combined);
    }

    private String stripNonProse(String text) {
        return NON_PROSE.matcher(text).replaceAll(" ").trim();
    }

    private List<String> words(String text) {
        return Arrays.stream(WHITESPACE.split(text.trim()))
                .filter(token -> !token.isEmpty())
                .filter(token -> CONTAINS_ALPHANUMERIC.matcher(token).matches())
                .collect(Collectors.toList());
    }

    private int countSentences(String text) {
        long terminators = SENTENCE_TERMINATORS.matcher(text).results().count();
        if (terminators == 0L) {
            return 1;
        }
        return (int) terminators;
    }

    private static int countSyllables(String word) {
        String cleaned = NON_LETTERS.matcher(word.toLowerCase()).replaceAll("");
        if (cleaned.isEmpty()) {
            return 1;
        }

        int syllables = 0;
        boolean previousWasVowel = false;
        for (int index = 0; index < cleaned.length(); index++) {
            boolean isVowel = VOWELS.indexOf(cleaned.charAt(index)) >= 0;
            if (isVowel && !previousWasVowel) {
                syllables++;
            }
            previousWasVowel = isVowel;
        }

        if (cleaned.endsWith("e") && !cleaned.endsWith("le") && syllables > 1) {
            syllables--;
        }

        return Math.max(1, syllables);
    }
}

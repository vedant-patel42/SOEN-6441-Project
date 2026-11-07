package services;

import models.Sentiment;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
/**
 * Classifies the text of a Mastodon post as happy, sad or neutral.
 *
 * <p>Implements the Sentiment-analysis individual task (section 4.3). The
 * analyser keeps its own small lists of "happy" and "sad" words, emojis and
 * emoticons. It counts how many happy and sad tokens a post's text contains and
 * applies the 70% rule from the specification:</p>
 * <ul>
 *   <li>more than 70% of the sentiment-bearing tokens happy &rarr; {@link Sentiment#HAPPY};</li>
 *   <li>more than 70% sad &rarr; {@link Sentiment#SAD};</li>
 *   <li>otherwise, or when the text carries no sentiment tokens &rarr; {@link Sentiment#NEUTRAL}.</li>
 * </ul>
 *
 * <p>All token counting uses the Java Streams API, as the task requires. The
 * analyser takes the post text as a plain {@code String}, so it stays
 * independent of how a post was obtained (REST now, streaming in Delivery 2) and
 * of the group's {@code Post} model.</p>
 *
 * <p>Parts of this class were generated with assistance from Claude (Anthropic),
 * using the prompt: "Java sentiment analyser for Mastodon post text using my own
 * happy/sad word, emoji and emoticon lists, the 70% rule, and the Java Streams
 * API; return a Sentiment enum." Reviewed and adapted by the author.</p>
 *
 * @author Vatsal Raviya
 */
public class SentimentAnalyzer {

    /** Percentage one side must strictly exceed to decide the sentiment. */
    private static final int THRESHOLD_PERCENT = 70;

    /** Own list of happy words (lower-case). */
    private static final Set<String> HAPPY_WORDS = Set.of(
            "happy", "joy", "love", "great", "awesome", "excellent", "good",
            "wonderful", "amazing", "fantastic", "delighted", "glad", "excited",
            "beautiful", "win", "best", "thanks", "thankful", "grateful", "nice",
            "cool", "yay", "congrats", "congratulations", "hooray", "pleased",
            "smile", "fun", "perfect", "brilliant");

    /** Own list of sad words (lower-case). */
    private static final Set<String> SAD_WORDS = Set.of(
            "sad", "unhappy", "hate", "terrible", "awful", "bad", "worst",
            "angry", "cry", "crying", "depressed", "depressing", "pain", "hurt",
            "disappointed", "fail", "failure", "broken", "sorry", "sick", "tired",
            "lonely", "miserable", "upset", "horrible", "annoyed", "frustrated",
            "worried", "afraid", "scared", "loss");

    /** Own list of happy emojis, by Unicode code point. */
    private static final Set<Integer> HAPPY_EMOJIS = Set.of(
            0x1F600, 0x1F604, 0x1F601, 0x1F60A, 0x1F642, 0x1F60D, 0x1F602,
            0x1F44D, 0x1F389, 0x1F60E, 0x1F970, 0x1F923);

    /** Own list of sad emojis, by Unicode code point. */
    private static final Set<Integer> SAD_EMOJIS = Set.of(
            0x1F622, 0x1F62D, 0x1F61E, 0x1F620, 0x1F621, 0x1F44E, 0x1F494,
            0x1F614, 0x1F61F, 0x1F626);

    /** Own list of happy emoticons. */
    private static final List<String> HAPPY_EMOTICONS = List.of(
            ":-)", ":)", ":-D", ":D", "=)", ";-)", ";)", ":')");

    /** Own list of sad emoticons. */
    private static final List<String> SAD_EMOTICONS = List.of(
            ":-(", ":(", ":'(", "=(", ":-/", ":/");

    /**
     * Classifies a post's text as happy, sad or neutral.
     *
     * @param content the post content; may be {@code null}, blank, or contain
     *                HTML as returned by Mastodon
     * @return the {@link Sentiment} for this text; {@link Sentiment#NEUTRAL} when
     *         the text is empty or carries no happy or sad tokens
     * @author Vatsal Raviya
     */
    public Sentiment analyse(String content) {
        if (content == null || content.isBlank()) {
            return Sentiment.NEUTRAL;
        }
        String text = stripHtml(content);
        String lower = text.toLowerCase();

        long happy = countWords(lower, HAPPY_WORDS)
                + countEmojis(text, HAPPY_EMOJIS)
                + countEmoticons(text, HAPPY_EMOTICONS);
        long sad = countWords(lower, SAD_WORDS)
                + countEmojis(text, SAD_EMOJIS)
                + countEmoticons(text, SAD_EMOTICONS);

        long total = happy + sad;
        if (total == 0) {
            return Sentiment.NEUTRAL;
        }
        if (happy * 100 > total * THRESHOLD_PERCENT) {
            return Sentiment.HAPPY;
        }
        if (sad * 100 > total * THRESHOLD_PERCENT) {
            return Sentiment.SAD;
        }
        return Sentiment.NEUTRAL;
    }

    /**
     * Classifies the overall sentiment of all posts retrieved for a search
     * query by pooling their text and applying the same 70% rule.
     *
     * @param contents the plain-text content of every retrieved post
     * @return the overall {@link Sentiment}; {@link Sentiment#NEUTRAL} when the
     *         list is {@code null} or empty
     * @author Vatsal Raviya
     */
    public Sentiment analyseOverall(List<String> contents) {
        if (contents == null || contents.isEmpty()) {
            return Sentiment.NEUTRAL;
        }
        String combined = contents.stream()
                .filter(Objects::nonNull)
                .collect(Collectors.joining(" "));
        return analyse(combined);
    }

    /**
     * Removes HTML tags from Mastodon content, replacing each tag with a space
     * so adjacent words do not merge.
     *
     * @param html the raw content, possibly containing HTML tags
     * @return the text with tags removed
     * @author Vatsal Raviya
     */
    private String stripHtml(String html) {
        return html.replaceAll("<[^>]*>", " ");
    }

    /**
     * Counts how many words of the given set appear in the text, using the
     * Java Streams API.
     *
     * @param lowerText the text, already lower-cased
     * @param words     the word set to match against
     * @return the number of matching words
     * @author Vatsal Raviya
     */
    private long countWords(String lowerText, Set<String> words) {
        return Arrays.stream(lowerText.split("[^a-z0-9]+"))
                .filter(words::contains)
                .count();
    }

    /**
     * Counts how many emoji code points of the given set appear in the text,
     * using the Java Streams API over the string's code points.
     *
     * @param text            the text to scan
     * @param emojiCodePoints the set of emoji code points to match
     * @return the number of matching emojis
     * @author Vatsal Raviya
     */
    private long countEmojis(String text, Set<Integer> emojiCodePoints) {
        return text.codePoints()
                .filter(emojiCodePoints::contains)
                .count();
    }

    /**
     * Counts the total occurrences of any emoticon in the given list, using the
     * Java Streams API.
     *
     * @param text      the text to scan
     * @param emoticons the emoticons to look for
     * @return the total number of emoticon occurrences
     * @author Vatsal Raviya
     */
    private long countEmoticons(String text, List<String> emoticons) {
        return emoticons.stream()
                .mapToInt(emoticon -> countOccurrences(text, emoticon))
                .sum();
    }

    /**
     * Counts the non-overlapping occurrences of a token within a text.
     *
     * @param text  the text to search
     * @param token the token to count
     * @return the number of non-overlapping occurrences
     * @author Vatsal Raviya
     */
    private int countOccurrences(String text, String token) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(token, idx)) >= 0) {
            count++;
            idx += token.length();
        }
        return count;
    }
}

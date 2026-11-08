package services.analysis;

import models.Post;
import models.Sentiment;

import javax.inject.Singleton;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Classifies a Mastodon post as happy, sad or neutral (task 4.3 b).
 *
 * <p>The analyser keeps its own lists of "happy" and "sad" words, emojis and
 * emoticons. For a post it counts how many happy and sad tokens the text
 * contains and applies the 70% rule:</p>
 *
 * <pre>
 *   happyShare = happy / (happy + sad)
 *   happyShare &gt; 0.70             -&gt; HAPPY
 *   sad / (happy + sad) &gt; 0.70     -&gt; SAD
 *   otherwise, or fewer than 2 tokens -&gt; NEUTRAL
 * </pre>
 *
 * <p>The comparison uses integer arithmetic ({@code happy * 100 > total * 70})
 * to avoid floating point, and the threshold is strict, so an exact 70% share
 * is NEUTRAL. A post needs at least two happy or sad tokens to be non-neutral, so one
 * incidental word cannot decide the sentiment; this also avoids
 * dividing by zero.</p>
 *
 * <p>Words are matched case-insensitively against whole tokens. Emojis and
 * emoticons are not separated by spaces like words, so they are detected
 * differently: emojis by scanning the text's Unicode code points, and
 * emoticons by searching the text for each known emoticon string.</p>
 *
 * <p>This class is the {@link SentimentClassifier} bound by Guice, so the
 * statistical analysis task (4.3 c) counts posts through it. It holds no state
 * and is a {@link Singleton}. Its core works on a plain {@code String}, so it
 * carries no Play or HTTP dependency and can be wrapped in an actor for
 * Delivery 2.</p>
 *
 * <p>Parts of this class were generated with assistance from Claude (Anthropic),
 * using the prompt: "Java sentiment analyser for Mastodon post text using my own
 * happy/sad word, emoji and emoticon lists, the 70% rule, and the Java Streams
 * API; implement SentimentClassifier and return a Sentiment." Reviewed and
 * adapted by the author.</p>
 *
 * @author Vatsal Raviya
 */
@Singleton
public class SentimentAnalyzer implements SentimentClassifier {

    /** Percentage one side must strictly exceed to decide the sentiment. */
    private static final int THRESHOLD_PERCENT = 70;

    /**
     * Minimum number of happy or sad tokens a post must contain before it is
     * classified as anything other than neutral. This stops a single
     * incidental word (for example one "bug" or "fail" in an otherwise
     * factual post) from deciding the sentiment of the whole post.
     */
    private static final int MIN_SENTIMENT_TOKENS = 2;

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
            "disappointed", "fail", "failure", "broken", "sorry",
            "lonely", "miserable", "upset", "horrible", "annoyed", "frustrated",
            "worried", "afraid", "scared");

    /** Own list of happy emojis, by Unicode code point. */
    private static final Set<Integer> HAPPY_EMOJIS = Set.of(
            0x1F600, 0x1F604, 0x1F601, 0x1F60A, 0x1F642, 0x1F60D, 0x1F602,
            0x1F44D, 0x1F389, 0x1F60E, 0x1F970, 0x1F923, 0x2764);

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
     * Classifies one post. Implements {@link SentimentClassifier#classify(Post)}.
     *
     * @param post the post to classify; a {@code null} post is NEUTRAL
     * @return the post's {@link Sentiment}, never {@code null}
     * @author Vatsal Raviya
     */
    @Override
    public Sentiment classify(Post post) {
        if (post == null) {
            return Sentiment.NEUTRAL;
        }
        return analyse(post.getContentText());
    }

    /**
     * Classifies a piece of text with the 70% rule.
     *
     * @param content the text; may be {@code null}, blank, or contain HTML
     * @return the {@link Sentiment}; NEUTRAL when empty or carrying no happy or
     *         sad tokens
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
        if (total < MIN_SENTIMENT_TOKENS) {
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
     * Computes the overall sentiment of all posts retrieved for a search query
     * as the sentiment held by the most posts. Each post is classified, the
     * posts are counted per sentiment with the Java Streams API, and the
     * largest group wins; a tie, or a neutral majority, yields NEUTRAL. This
     * keeps the overall indicator consistent with the per-post badges and the
     * statistics panel, rather than letting a few scattered words across many
     * neutral posts decide the result.
     *
     * @param posts the posts retrieved; may be {@code null}, empty, or contain
     *              {@code null} entries, which are ignored
     * @return the dominant {@link Sentiment}; NEUTRAL when there are no posts
     * @author Vatsal Raviya
     */
    public Sentiment overallSentiment(List<Post> posts) {
        if (posts == null || posts.isEmpty()) {
            return Sentiment.NEUTRAL;
        }
        Map<Sentiment, Long> counts = posts.stream()
                .filter(Objects::nonNull)
                .map(this::classify)
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        long happy = counts.getOrDefault(Sentiment.HAPPY, 0L);
        long sad = counts.getOrDefault(Sentiment.SAD, 0L);
        long neutral = counts.getOrDefault(Sentiment.NEUTRAL, 0L);
        if (happy > sad && happy > neutral) {
            return Sentiment.HAPPY;
        }
        if (sad > happy && sad > neutral) {
            return Sentiment.SAD;
        }
        return Sentiment.NEUTRAL;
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

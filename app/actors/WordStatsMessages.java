
package actors;

import models.Post;
import org.apache.pekko.actor.typed.ActorRef;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Defines the messages used by the WordStatsActor to process
 * word statistics requests and return the calculated results.
 *
 * @author Ajita Jane Antony Vincent
 */
public final class WordStatsMessages {

    /**
     * Private constructor to prevent instantiation of this utility class.
     */
    private WordStatsMessages() {
    }

    /**
     * Marker interface for commands handled by the WordStatsActor.
     */
    public interface Command {
    }

    /**
     * Message requesting the calculation of word frequencies
     * from a collection of posts associated with a hashtag.
     *
     * @param hashtag the hashtag being analyzed
     * @param posts the list of posts to analyze
     * @param replyTo the actor reference to which the result is sent
     */
    public record ComputeWordStats(
            String hashtag,
            List<Post> posts,
            ActorRef<WordStatsResult> replyTo
    ) implements Command {

        /**
         * Validates the required fields and creates a defensive copy
         * of the supplied posts.
         *
         * @throws NullPointerException if hashtag or replyTo is null
         */
        public ComputeWordStats {
            hashtag = Objects.requireNonNull(hashtag, "hashtag");

            posts = posts == null
                    ? Collections.emptyList()
                    : List.copyOf(posts);

            replyTo = Objects.requireNonNull(replyTo, "replyTo");
        }
    }

    /**
     * Represents the calculated word frequencies for a hashtag.
     *
     * @param hashtag the hashtag that was analyzed
     * @param frequencies a map containing words and their frequencies
     */
    public record WordStatsResult(
            String hashtag,
            Map<String, Long> frequencies
    ) {

        /**
         * Validates the result fields and creates an unmodifiable
         * copy of the word-frequency map.
         *
         * @throws NullPointerException if hashtag or frequencies is null
         */
        public WordStatsResult {
            hashtag = Objects.requireNonNull(hashtag, "hashtag");

            frequencies = Collections.unmodifiableMap(
                    new LinkedHashMap<>(
                            Objects.requireNonNull(frequencies, "frequencies")
                    )
            );
        }
    }
}

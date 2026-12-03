
package actors;

import models.Post;
import org.apache.pekko.actor.typed.ActorRef;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Message protocol for WordStatsActor.
 *
 * @author Ajita Jane Antony Vincent
 */
public final class WordStatsMessages {

    private WordStatsMessages() {
    }

    public interface Command {
    }

    /**
     * Requests word-frequency calculation for a collection of posts.
     *
     * @param hashtag hashtag associated with the posts
     * @param posts posts to analyse
     * @param replyTo destination for the result
     */
    public record ComputeWordStats(
            String hashtag,
            List<Post> posts,
            ActorRef<WordStatsResult> replyTo
    ) implements Command {

        public ComputeWordStats {
            Objects.requireNonNull(hashtag);
            Objects.requireNonNull(replyTo);
            posts = posts == null
                    ? List.of()
                    : Collections.unmodifiableList(new ArrayList<>(posts));
        }
    }

    /**
     * Contains the calculated word frequencies.
     *
     * @param hashtag hashtag associated with the result
     * @param frequencies words and their frequencies
     */
    public record WordStatsResult(
            String hashtag,
            Map<String, Long> frequencies
    ) {
        public WordStatsResult {
            Objects.requireNonNull(hashtag);
            Objects.requireNonNull(frequencies);
            frequencies = Collections.unmodifiableMap(frequencies);
        }
    }
}

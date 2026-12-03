package actors;

import models.Post;
import org.apache.pekko.actor.typed.ActorRef;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
/**
 * @author Ajita Jane Antony Vincent
 */
public final class WordStatsMessages {

    private WordStatsMessages() {
    }

    public interface Command {
    }

    public record ComputeWordStats(
            String hashtag,
            List<Post> posts,
            ActorRef<WordStatsResult> replyTo
    ) implements Command {

        public ComputeWordStats {
            hashtag = Objects.requireNonNull(hashtag, "hashtag");

            posts = posts == null
                    ? Collections.emptyList()
                    : List.copyOf(posts);

            replyTo = Objects.requireNonNull(replyTo, "replyTo");
        }
    }

    public record WordStatsResult(
            String hashtag,
            Map<String, Long> frequencies
    ) {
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

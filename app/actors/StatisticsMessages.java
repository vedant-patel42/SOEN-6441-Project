package actors;

import models.Post;
import models.PostStatistics;
import org.apache.pekko.actor.typed.ActorRef;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Message classes (the protocol) of {@link StatisticsActor}.
 *
 * <p>Messages are immutable records so they can be passed safely between
 * actors. The actor accepts {@link Command} messages and answers with a
 * {@link StatisticsResult}.</p>
 *
 * @author Om Patel
 */
public final class StatisticsMessages {

    /**
     * Not instantiable; this class only groups the message types.
     *
     * @author Om Patel
     */
    private StatisticsMessages() {
    }

    /**
     * Marker interface for every message {@link StatisticsActor} accepts.
     *
     * @author Om Patel
     */
    public interface Command {
    }

    /**
     * Asks the actor to compute the statistics of the posts currently shown
     * for one search.
     *
     * <p>The post list is copied, so later changes by the sender do not
     * affect the message. A {@code null} list is treated as empty.</p>
     *
     * @param hashtag the search the posts belong to, echoed in the reply so
     *                the sender can match it to the right search
     * @param posts   the posts to analyse
     * @param replyTo where the {@link StatisticsResult} is sent
     * @author Om Patel
     */
    public record ComputeStatistics(String hashtag,
                                    List<Post> posts,
                                    ActorRef<StatisticsResult> replyTo) implements Command {

        /**
         * Validates the message and makes an unmodifiable copy of the posts.
         *
         * @author Om Patel
         */
        public ComputeStatistics {
            Objects.requireNonNull(hashtag, "hashtag must not be null");
            Objects.requireNonNull(replyTo, "replyTo must not be null");
            posts = posts == null
                    ? List.of()
                    : Collections.unmodifiableList(new ArrayList<>(posts));
        }
    }

    /**
     * Reply of {@link StatisticsActor}: the statistics of one search.
     *
     * @param hashtag    the search these statistics belong to
     * @param statistics total, positive, negative, neutral and failed counts
     * @author Om Patel
     */
    public record StatisticsResult(String hashtag, PostStatistics statistics) {

        /**
         * Validates the reply.
         *
         * @author Om Patel
         */
        public StatisticsResult {
            Objects.requireNonNull(hashtag, "hashtag must not be null");
            Objects.requireNonNull(statistics, "statistics must not be null");
        }
    }
}
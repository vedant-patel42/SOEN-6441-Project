package actors;

import models.AuthorStat;
import models.Post;
import org.apache.pekko.actor.typed.ActorRef;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Message classes (the protocol) of {@link AuthorAnalysisActor}.
 *
 * <p>The actor accepts {@link Command} messages and answers with an
 * {@link AuthorsResult}. Both messages are immutable records, so they can be
 * passed between actors without any copying or locking by the receiver.</p>
 *
 * @author Jeyasurya Chandrasekaran
 */
public final class AuthorMessages {

    /**
     * Not instantiable; this class only groups the message types.
     *
     * @author Jeyasurya Chandrasekaran
     */
    private AuthorMessages() {
    }

    /**
     * Marker interface for every message {@link AuthorAnalysisActor} accepts.
     *
     * @author Jeyasurya Chandrasekaran
     */
    public interface Command {
    }

    /**
     * Asks the actor for the top authors among the posts currently shown for
     * one search.
     *
     * <p>The post list is copied, so later changes by the sender cannot affect
     * the message. A {@code null} list is treated as empty. Individual
     * {@code null} posts are kept; the analyser skips them.</p>
     *
     * @param hashtag the search the posts belong to, echoed in the reply so the
     *                sender can match it to the right search
     * @param posts   the posts to analyse
     * @param replyTo where the {@link AuthorsResult} is sent
     * @author Jeyasurya Chandrasekaran
     */
    public record AnalyzeAuthors(String hashtag,
                                 List<Post> posts,
                                 ActorRef<AuthorsResult> replyTo) implements Command {

        /**
         * Validates the message and makes an unmodifiable copy of the posts.
         *
         * @author Jeyasurya Chandrasekaran
         */
        public AnalyzeAuthors {
            Objects.requireNonNull(hashtag, "hashtag must not be null");
            Objects.requireNonNull(replyTo, "replyTo must not be null");
            posts = posts == null
                    ? List.of()
                    : Collections.unmodifiableList(new ArrayList<>(posts));
        }
    }

    /**
     * Reply of {@link AuthorAnalysisActor}: the top authors of one search,
     * ordered by post count (highest first), ties by account.
     *
     * <p>A {@code null} list is treated as empty; any other list is copied.</p>
     *
     * @param hashtag the search these authors belong to
     * @param authors the ranked authors, at most
     *                {@link services.analysis.AuthorAnalyzer#DEFAULT_LIMIT}
     * @author Jeyasurya Chandrasekaran
     */
    public record AuthorsResult(String hashtag, List<AuthorStat> authors) {

        /**
         * Validates the reply and makes an unmodifiable copy of the authors.
         *
         * @author Jeyasurya Chandrasekaran
         */
        public AuthorsResult {
            Objects.requireNonNull(hashtag, "hashtag must not be null");
            authors = authors == null ? List.of() : List.copyOf(authors);
        }
    }
}

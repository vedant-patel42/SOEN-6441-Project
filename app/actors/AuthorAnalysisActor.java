package actors;

import actors.AuthorMessages.AnalyzeAuthors;
import actors.AuthorMessages.AuthorsResult;
import actors.AuthorMessages.Command;
import models.AuthorStat;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;
import services.analysis.AuthorAnalyzer;

import java.util.List;
import java.util.Objects;

/**
 * Pekko Typed actor for the author analysis task (Delivery 2, individual
 * part 4.3 d).
 *
 * <p>It performs the same operation as in Delivery 1 by delegating to the
 * unchanged {@link AuthorAnalyzer}: for every {@link AnalyzeAuthors} message
 * it ranks the authors of the given posts by how many posts each wrote, keeps
 * the top {@link AuthorAnalyzer#DEFAULT_LIMIT}, and replies to the sender with
 * an {@link AuthorsResult}.</p>
 *
 * <p>The actor keeps no state between messages, so a single instance is shared
 * by every connected user. It is spawned and supervised by
 * {@link SupervisorActor}, which restarts it if processing a message throws.</p>
 *
 * @author Jeyasurya Chandrasekaran
 */
public final class AuthorAnalysisActor extends AbstractBehavior<Command> {

    /** Ranks the authors; the same class used in Delivery 1. */
    private final AuthorAnalyzer analyzer;

    /**
     * Returns the behaviour to spawn.
     *
     * @param analyzer the analyser that ranks the authors
     * @return a behaviour handling {@link Command}
     * @throws NullPointerException if {@code analyzer} is {@code null}
     * @author Jeyasurya Chandrasekaran
     */
    public static Behavior<Command> create(AuthorAnalyzer analyzer) {
        Objects.requireNonNull(analyzer, "analyzer must not be null");
        return Behaviors.setup(context -> new AuthorAnalysisActor(context, analyzer));
    }

    /**
     * Creates the actor. Use {@link #create(AuthorAnalyzer)} instead.
     *
     * @param context  the actor context
     * @param analyzer the analyser that ranks the authors
     * @author Jeyasurya Chandrasekaran
     */
    private AuthorAnalysisActor(ActorContext<Command> context, AuthorAnalyzer analyzer) {
        super(context);
        this.analyzer = analyzer;
    }

    /**
     * Declares which messages the actor handles.
     *
     * @return the message handlers
     * @author Jeyasurya Chandrasekaran
     */
    @Override
    public Receive<Command> createReceive() {
        return newReceiveBuilder()
                .onMessage(AnalyzeAuthors.class, this::onAnalyzeAuthors)
                .build();
    }

    /**
     * Ranks the authors of the posts in the message and replies to the sender.
     *
     * @param message the request
     * @return this same behaviour, since the actor keeps no state
     * @author Jeyasurya Chandrasekaran
     */
    private Behavior<Command> onAnalyzeAuthors(AnalyzeAuthors message) {
        List<AuthorStat> topAuthors = analyzer.topAuthors(message.posts());
        message.replyTo().tell(new AuthorsResult(message.hashtag(), topAuthors));
        return this;
    }
}

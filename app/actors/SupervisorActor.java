package actors;

import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.SupervisorStrategy;
import org.apache.pekko.actor.typed.Terminated;
import models.WordStats;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;
import services.analysis.AuthorAnalyzer;
import services.analysis.ReadabilityAnalyzer;
import services.analysis.SentimentAnalyzer;
import services.analysis.StatisticsAnalyzer;

import java.time.Duration;
import java.util.Objects;

/**
 * Owns the analysis actors and defines what happens when one fails.
 *
 * <p>Delivery 2's coding guidelines require that "errors and exceptions must be
 * handled in a supervisor actor, which must define a failure handling strategy
 * (e.g., restarting the child actors)". This class is that actor.</p>
 *
 * <p><strong>Supervision works differently in Pekko Typed than in Classic,
 * and the difference is worth knowing.</strong> In Classic, a parent declares
 * one {@code SupervisorStrategy} covering all of its children. In Typed there
 * is no such parent-wide switch: a strategy is attached to a <em>behaviour</em>
 * when it is spawned, by wrapping it:</p>
 *
 * <pre>
 *   Behaviors.supervise(child).onFailure(SupervisorStrategy.restart())
 * </pre>
 *
 * <p>So a "supervisor actor" in Typed is an actor that spawns children and
 * wraps each one in its chosen strategy. That is what the constructor below
 * does, which is also why the strategy is visible in the code rather than
 * hidden in a lifecycle method.</p>
 *
 * <p>The task actors are spawned <strong>once</strong> and shared by every
 * connected user, which is safe because each is stateless. They are handed out
 * on request through {@link GetTaskActors}.</p>
 *
 * @author Vedant Patel
 */
public class SupervisorActor extends AbstractBehavior<SupervisorActor.Command> {

    /** Everything this actor accepts. */
    public interface Command {
    }

    /**
     * Asks for the shared task actors.
     *
     * <p>A {@link UserActor} sends this once on connection rather than being
     * handed the references at construction, so that a restarted task actor is
     * picked up by later requests without the user actor being rebuilt.</p>
     */
    public static final class GetTaskActors implements Command {

        /** Where the {@link TaskActors} reply should be sent. */
        public final ActorRef<TaskActors> replyTo;

        /**
         * Creates the request.
         *
         * @param replyTo the actor that should receive the reply
         */
        public GetTaskActors(ActorRef<TaskActors> replyTo) {
            this.replyTo = replyTo;
        }
    }

    /**
     * The references to the shared analysis actors.
     *
     * <p>Currently carries one field. As each teammate lands their own actor
     * for their individual task &mdash; sentiment, statistics, author
     * analysis, word statistics &mdash; a field is added here and spawned in
     * the constructor alongside the readability actor. One message class to
     * extend rather than five.</p>
     */
    public static final class TaskActors {

        /** The readability analysis actor (individual part, Vedant Patel). */
        public final ActorRef<ReadabilityActor.Command> readability;

        /** The sentiment analysis actor (individual part, Vatsal Raviya). */
        public final ActorRef<SentimentActor.Command> sentiment;

        /** The statistical analysis actor (individual part, Om Patel). */
        public final ActorRef<StatisticsMessages.Command> statistics;

        /** The author analysis actor (individual part, Jeyasurya Chandrasekaran). */
        public final ActorRef<AuthorMessages.Command> authors;

        /** The word-frequency actor (individual part, Ajita Jane Antony Vincent). */
        public final ActorRef<WordStatsMessages.Command> wordStats;

        /**
         * Creates the reply.
         *
         * @param readability the readability analysis actor
         * @param sentiment   the sentiment analysis actor
         * @param statistics  the statistical analysis actor
         * @param authors     the author analysis actor
         */
        public TaskActors(ActorRef<ReadabilityActor.Command> readability,
                          ActorRef<SentimentActor.Command> sentiment,
                          ActorRef<StatisticsMessages.Command> statistics,
                          ActorRef<AuthorMessages.Command> authors,
                          ActorRef<WordStatsMessages.Command> wordStats) {
            this.readability = readability;
            this.sentiment = sentiment;
            this.statistics = statistics;
            this.authors = authors;
            this.wordStats = wordStats;
        }

        /** Backwards-compatible constructor for existing four-actor callers. */
        public TaskActors(ActorRef<ReadabilityActor.Command> readability,
                          ActorRef<SentimentActor.Command> sentiment,
                          ActorRef<StatisticsMessages.Command> statistics,
                          ActorRef<AuthorMessages.Command> authors) {
            this(readability, sentiment, statistics, authors, null);
        }
    }

    /**
     * How many times a child may be restarted inside {@link #RESTART_WINDOW}
     * before it is stopped for good.
     *
     * <p>A bare {@code restart()} would retry forever. If a child fails on
     * every message &mdash; a genuine bug rather than a transient fault
     * &mdash; that becomes an endless restart loop that floods the log and
     * hides the cause. A limit means a persistently broken child stops and
     * reports itself.</p>
     */
    public static final int MAX_RESTARTS = 5;

    /** The window over which {@link #MAX_RESTARTS} is counted. */
    public static final Duration RESTART_WINDOW = Duration.ofMinutes(1);

    /** The shared readability actor, spawned once and supervised. */
    private final ActorRef<ReadabilityActor.Command> readability;

    /** The shared sentiment actor, spawned once and supervised. */
    private final ActorRef<SentimentActor.Command> sentiment;

    /** The shared statistics actor, spawned once. */
    private final ActorRef<StatisticsMessages.Command> statistics;

    /** The shared author analysis actor, spawned once and supervised. */
    private final ActorRef<AuthorMessages.Command> authors;

    /** The shared word-frequency actor, spawned once and supervised. */
    private final ActorRef<WordStatsMessages.Command> wordStats;

    /**
     * Returns the behaviour to spawn.
     *
     * <p>The analysers are passed through to the children. Guice cannot inject
     * into an actor, so the dependencies travel down from the Guice module that
     * spawns this supervisor.</p>
     *
     * @param readabilityAnalyzer the readability analyser (Vedant Patel)
     * @param sentimentAnalyzer   the sentiment analyser (Vatsal Raviya)
     * @param statisticsAnalyzer  the statistics analyser (Om Patel)
     * @param authorAnalyzer      the author analyser (Jeyasurya Chandrasekaran)
     * @return a behaviour handling {@link Command}
     */
    public static Behavior<Command> create(ReadabilityAnalyzer readabilityAnalyzer,
                                           SentimentAnalyzer sentimentAnalyzer,
                                           StatisticsAnalyzer statisticsAnalyzer,
                                           AuthorAnalyzer authorAnalyzer) {
        return Behaviors.setup(context -> new SupervisorActor(
                context, readabilityAnalyzer, sentimentAnalyzer, statisticsAnalyzer,
                authorAnalyzer));
    }

    /**
     * Spawns the task actors and watches each one.
     *
     * @param context             this actor's context
     * @param readabilityAnalyzer the readability analyser
     * @param sentimentAnalyzer   the sentiment analyser
     * @param statisticsAnalyzer  the statistics analyser
     * @param authorAnalyzer      the author analyser
     */
    private SupervisorActor(ActorContext<Command> context,
                            ReadabilityAnalyzer readabilityAnalyzer,
                            SentimentAnalyzer sentimentAnalyzer,
                            StatisticsAnalyzer statisticsAnalyzer,
                            AuthorAnalyzer authorAnalyzer) {
        super(context);
        Objects.requireNonNull(readabilityAnalyzer, "readabilityAnalyzer must not be null");
        Objects.requireNonNull(sentimentAnalyzer, "sentimentAnalyzer must not be null");
        Objects.requireNonNull(statisticsAnalyzer, "statisticsAnalyzer must not be null");
        Objects.requireNonNull(authorAnalyzer, "authorAnalyzer must not be null");

        this.readability = context.spawn(supervised(ReadabilityActor.create(readabilityAnalyzer)),
                "readability");
        this.sentiment = context.spawn(supervised(SentimentActor.create(sentimentAnalyzer)),
                "sentiment");

        // Not wrapped, and deliberately so. StatisticsActor.create already
        // returns a behaviour wrapped in its own strategy
        // (restart on RuntimeException, unlimited). In Typed the innermost
        // strategy decides, so wrapping it again here would be code that reads
        // as though it imposes the restart limit while the inner strategy
        // actually handles every RuntimeException first. Spawning it as its
        // author wrote it, and watching it like the others, is honest about
        // which strategy is in force.
        this.statistics = context.spawn(StatisticsActor.create(statisticsAnalyzer), "statistics");
        this.authors = context.spawn(supervised(AuthorAnalysisActor.create(authorAnalyzer)),
                "authors");
        this.wordStats = context.spawn(
                supervised(WordStatsActor.create()), "wordStats");

        // Watching turns a child's death into a Terminated signal delivered to
        // this actor, so a child that exhausts its restart limit is noticed and
        // logged instead of disappearing silently.
        context.watch(readability);
        context.watch(sentiment);
        context.watch(statistics);
        context.watch(authors);
        context.watch(wordStats);

        context.getLog().info("Supervisor started with task actors {}, {}, {}, {}, {}",
                readability.path().name(), sentiment.path().name(), statistics.path().name(),
                authors.path().name(), wordStats.path().name());
    }

    /**
     * Wraps a behaviour in this supervisor's failure strategy.
     *
     * <p>Extracted because the wrapping is the strategy: writing it once means
     * a later child cannot accidentally be spawned with a different limit, or
     * with none.</p>
     *
     * @param behavior the child behaviour to supervise
     * @param <T>      the child's message type
     * @return the same behaviour, supervised
     */
    private static <T> Behavior<T> supervised(Behavior<T> behavior) {
        return Behaviors.supervise(behavior)
                .onFailure(SupervisorStrategy.restart().withLimit(MAX_RESTARTS, RESTART_WINDOW));
    }

    /**
     * Maps each message and signal to its handler.
     *
     * <p>Note {@code onSignal} alongside {@code onMessage}: signals are
     * lifecycle events from Pekko itself rather than messages another actor
     * sent, and {@link Terminated} is how a watched child's death arrives.</p>
     *
     * @return this actor's receive table
     */
    @Override
    public Receive<Command> createReceive() {
        return newReceiveBuilder()
                .onMessage(GetTaskActors.class, this::onGetTaskActors)
                .onSignal(Terminated.class, this::onChildTerminated)
                .build();
    }

    /**
     * Hands back the shared task actor references.
     *
     * @param message the request
     * @return {@code this}; the behaviour is unchanged
     */
    private Behavior<Command> onGetTaskActors(GetTaskActors message) {
        message.replyTo.tell(new TaskActors(readability, sentiment, statistics, authors, wordStats));
        return this;
    }

    /**
     * Logs a child that has stopped permanently.
     *
     * <p>Reached only once a child has exhausted {@link #MAX_RESTARTS}, since
     * a restart replaces the behaviour without terminating the actor. The
     * supervisor itself stays alive: a dead analysis actor should degrade one
     * panel, not take down every connected user.</p>
     *
     * @param signal the termination signal naming the dead child
     * @return {@code this}; the supervisor keeps running
     */
    private Behavior<Command> onChildTerminated(Terminated signal) {
        getContext().getLog().error(
                "Analysis actor {} stopped permanently after exceeding {} restarts in {}",
                signal.getRef().path(), MAX_RESTARTS, RESTART_WINDOW);
        return this;
    }
}

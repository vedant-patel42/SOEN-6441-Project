package actors;

import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.SupervisorStrategy;
import org.apache.pekko.actor.typed.Terminated;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;
import services.analysis.ReadabilityAnalyzer;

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

        /** The readability analysis actor. */
        public final ActorRef<ReadabilityActor.Command> readability;

        /**
         * Creates the reply.
         *
         * @param readability the readability analysis actor
         */
        public TaskActors(ActorRef<ReadabilityActor.Command> readability) {
            this.readability = readability;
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

    /**
     * Returns the behaviour to spawn.
     *
     * <p>The analyser is passed through to the readability actor. Guice cannot
     * inject into an actor, so the dependency travels down from the Guice
     * module that spawns this supervisor.</p>
     *
     * @param analyzer the readability analyser the child should use
     * @return a behaviour handling {@link Command}
     */
    public static Behavior<Command> create(ReadabilityAnalyzer analyzer) {
        return Behaviors.setup(context -> new SupervisorActor(context, analyzer));
    }

    /**
     * Spawns the task actors, each wrapped in the failure strategy.
     *
     * @param context  this actor's context
     * @param analyzer the readability analyser the child should use
     */
    private SupervisorActor(ActorContext<Command> context, ReadabilityAnalyzer analyzer) {
        super(context);
        Objects.requireNonNull(analyzer, "analyzer must not be null");

        this.readability = context.spawn(
                Behaviors.supervise(ReadabilityActor.create(analyzer))
                        .onFailure(SupervisorStrategy
                                .restart()
                                .withLimit(MAX_RESTARTS, RESTART_WINDOW)),
                "readability");

        // Watching turns a child's death into a Terminated signal delivered to
        // this actor, so a child that exhausts its restart limit is noticed and
        // logged instead of disappearing silently.
        context.watch(readability);

        context.getLog().info("Supervisor started with readability actor at {}",
                readability.path());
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
        message.replyTo.tell(new TaskActors(readability));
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

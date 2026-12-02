package actors;

import actors.StatisticsMessages.Command;
import actors.StatisticsMessages.ComputeStatistics;
import actors.StatisticsMessages.StatisticsResult;
import models.PostStatistics;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.SupervisorStrategy;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;
import services.analysis.StatisticsAnalyzer;

import java.util.Objects;

/**
 * Pekko Typed actor for the statistical analysis task (Delivery 2).
 *
 * <p>It performs the same operation as in Delivery 1 by delegating to the
 * unchanged {@link StatisticsAnalyzer}: for every {@link ComputeStatistics}
 * message it computes the total, positive, negative and neutral counts of
 * the posts and replies with a {@link StatisticsResult}.</p>
 *
 * <p>The actor holds no state, so it is supervised with a restart
 * strategy: if an unexpected exception occurs while processing one
 * message, the actor is restarted and keeps serving later messages.</p>
 *
 * @author Om Patel
 */
public final class StatisticsActor extends AbstractBehavior<Command> {

    /** Computes the statistics; the same class used in Delivery 1. */
    private final StatisticsAnalyzer analyzer;

    /**
     * Creates the behavior of a supervised statistics actor.
     *
     * @param analyzer the analyzer that computes the statistics
     * @return the actor's behavior, restarted on failure
     * @author Om Patel
     */
    public static Behavior<Command> create(StatisticsAnalyzer analyzer) {
        Objects.requireNonNull(analyzer, "analyzer must not be null");
        return Behaviors.supervise(
                        Behaviors.<Command>setup(context -> new StatisticsActor(context, analyzer)))
                .onFailure(RuntimeException.class, SupervisorStrategy.restart());
    }

    /**
     * Creates the actor. Use {@link #create(StatisticsAnalyzer)} instead.
     *
     * @param context  the actor context
     * @param analyzer the analyzer that computes the statistics
     * @author Om Patel
     */
    private StatisticsActor(ActorContext<Command> context, StatisticsAnalyzer analyzer) {
        super(context);
        this.analyzer = analyzer;
    }

    /**
     * Declares which messages the actor handles.
     *
     * @return the message handlers
     * @author Om Patel
     */
    @Override
    public Receive<Command> createReceive() {
        return newReceiveBuilder()
                .onMessage(ComputeStatistics.class, this::onComputeStatistics)
                .build();
    }

    /**
     * Computes the statistics of the posts in the message and replies to
     * the sender.
     *
     * @param message the request
     * @return this same behavior, since the actor keeps no state
     * @author Om Patel
     */
    private Behavior<Command> onComputeStatistics(ComputeStatistics message) {
        PostStatistics statistics = analyzer.analyze(message.posts());
        message.replyTo().tell(new StatisticsResult(message.hashtag(), statistics));
        return this;
    }
}
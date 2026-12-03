
package actors;

import models.WordStats;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;

/**
 * Pekko Typed actor that calculates word frequencies for Mastodon posts.
 *
 * @author Ajita Jane Antony Vincent
 */
public class WordStatsActor
        extends AbstractBehavior<WordStatsMessages.Command> {

    private final WordStats wordStats;

    /**
     * Creates the actor behaviour.
     *
     * @param wordStats word-frequency calculation service
     * @return actor behaviour
     */
    public static Behavior<WordStatsMessages.Command> create(
            WordStats wordStats) {

        return Behaviors.setup(
                context -> new WordStatsActor(context, wordStats)
        );
    }

    /**
     * Constructs the actor.
     *
     * @param context actor context
     * @param wordStats calculation service
     */
    private WordStatsActor(
            ActorContext<WordStatsMessages.Command> context,
            WordStats wordStats) {

        super(context);
        this.wordStats = java.util.Objects.requireNonNull(wordStats);
    }

    /**
     * Defines the messages accepted by this actor.
     *
     * @return receive behaviour
     */
    @Override
    public Receive<WordStatsMessages.Command> createReceive() {
        return newReceiveBuilder()
                .onMessage(
                        WordStatsMessages.ComputeWordStats.class,
                        this::onComputeWordStats
                )
                .build();
    }

    /**
     * Calculates word frequencies and sends the result to the requester.
     *
     * @param message calculation request
     * @return current actor behaviour
     */
    private Behavior<WordStatsMessages.Command> onComputeWordStats(
            WordStatsMessages.ComputeWordStats message) {

        var frequencies =
                wordStats.calculateWordStats(message.posts());

        message.replyTo().tell(
                new WordStatsMessages.WordStatsResult(
                        message.hashtag(),
                        frequencies
                )
        );

        return this;
    }
}

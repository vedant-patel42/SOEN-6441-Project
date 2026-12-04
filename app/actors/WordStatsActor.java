
package actors;

import models.Post;
import models.WordStats;

import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Pekko Typed actor responsible for calculating word frequencies
 * from a collection of posts.
 *
 *  * @author Ajita Jane Antony Vincent
 *
 * <p>The actor receives {@link WordStatsMessages.ComputeWordStats}
 * messages, delegates the calculation to a {@link WordStats} analyzer,
 * and sends the resulting frequencies back to the requesting actor.</p>
 *
 * <p>The analyzer is injected as a function, allowing the production
 * implementation to use {@link WordStats} while tests can supply
 * custom analyzers.</p>
 */
public class WordStatsActor
        extends AbstractBehavior<WordStatsMessages.Command> {

    /** Function used to calculate word frequencies from posts. */
    private final Function<List<Post>, Map<String, Long>> analyzer;

    /**
     * Creates a WordStatsActor with the supplied actor context and analyzer.
     *
     * @param context the actor context
     * @param analyzer function that calculates word frequencies
     */
    private WordStatsActor(
            ActorContext<WordStatsMessages.Command> context,
            Function<List<Post>, Map<String, Long>> analyzer
    ) {
        super(context);
        this.analyzer = analyzer;
    }

    /**
     * Creates the production WordStatsActor using the default
     * {@link WordStats} implementation.
     *
     * @return the behavior of the word statistics actor
     */
    public static Behavior<WordStatsMessages.Command> create() {
        WordStats wordStats = new WordStats();
        return create(posts -> wordStats.calculateWordStats(posts));
    }

    /**
     * Creates a WordStatsActor with a custom analyzer.
     *
     * <p>This factory method is primarily useful for testing, as it allows
     * a custom word-frequency calculation function to be injected.</p>
     *
     * @param analyzer function that accepts posts and returns word frequencies
     * @return the behavior of the word statistics actor
     * @throws NullPointerException if the analyzer is null
     */
    public static Behavior<WordStatsMessages.Command> create(
            Function<List<Post>, Map<String, Long>> analyzer
    ) {
        Objects.requireNonNull(analyzer, "analyzer must not be null");

        return Behaviors.setup(context ->
                new WordStatsActor(context, analyzer)
        );
    }

    /**
     * Defines the messages handled by this actor.
     *
     * @return the actor's message receive behavior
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
     * Processes a word statistics request.
     *
     * <p>Calculates the word frequencies from the supplied posts and
     * sends a {@link WordStatsMessages.WordStatsResult} to the
     * requesting actor.</p>
     *
     * @param message the word statistics request containing the hashtag,
     *                posts, and reply recipient
     * @return the current actor behavior
     */
    private Behavior<WordStatsMessages.Command> onComputeWordStats(
            WordStatsMessages.ComputeWordStats message
    ) {
        Map<String, Long> frequencies =
                analyzer.apply(message.posts());

        message.replyTo().tell(
                new WordStatsMessages.WordStatsResult(
                        message.hashtag(),
                        frequencies
                )
        );

        return this;
    }
}

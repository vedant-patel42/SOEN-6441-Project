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
 * @author Ajita Jane Antony Vincent
 */
public class WordStatsActor
        extends AbstractBehavior<WordStatsMessages.Command> {

    private final Function<List<Post>, Map<String, Long>> analyzer;

    private WordStatsActor(
            ActorContext<WordStatsMessages.Command> context,
            Function<List<Post>, Map<String, Long>> analyzer
    ) {
        super(context);
        this.analyzer = analyzer;
    }

    // Normal production actor creation
    public static Behavior<WordStatsMessages.Command> create() {
        WordStats wordStats = new WordStats();
        return create(posts -> wordStats.calculateWordStats(posts));
    }

    // Allows custom analyzers in tests
    public static Behavior<WordStatsMessages.Command> create(
            Function<List<Post>, Map<String, Long>> analyzer
    ) {
        Objects.requireNonNull(analyzer, "analyzer must not be null");

        return Behaviors.setup(context ->
                new WordStatsActor(context, analyzer)
        );
    }

    @Override
    public Receive<WordStatsMessages.Command> createReceive() {
        return newReceiveBuilder()
                .onMessage(
                        WordStatsMessages.ComputeWordStats.class,
                        this::onComputeWordStats
                )
                .build();
    }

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

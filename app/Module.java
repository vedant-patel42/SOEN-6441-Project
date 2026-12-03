import actors.SupervisorActor;
import com.google.inject.AbstractModule;
import com.google.inject.Provides;
import org.apache.pekko.actor.ActorSystem;
import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.javadsl.Adapter;
import services.analysis.AuthorAnalyzer;
import services.analysis.ReadabilityAnalyzer;
import services.analysis.SentimentAnalyzer;
import services.analysis.StatisticsAnalyzer;

import javax.inject.Singleton;

/**
 * The bridge between Guice and Pekko.
 *
 * <p>Guice cannot inject into an actor, and the reason is structural rather
 * than a limitation to work around: Pekko constructs actors itself, from a
 * {@code Behavior}, so there is no constructor for Guice to call. Something
 * has to stand between the two worlds, and this is it. It takes the analysers
 * from Guice and hands them to {@link SupervisorActor} as plain constructor
 * arguments.</p>
 *
 * <p>This class lives in the root package and is named {@code Module} for one
 * reason: Play looks for exactly that and loads it automatically. There is no
 * entry in {@code conf/application.conf} enabling it, and adding one would be
 * wrong &mdash; the convention is the configuration.</p>
 *
 * <p>{@code @Singleton} is load-bearing, not decoration. Without it Guice
 * would call the provider method again for every injection point, and the
 * second {@link Adapter#spawn} with the name {@code "supervisor"} would fail:
 * actor names are unique per system.</p>
 *
 * <p>One consequence worth knowing when looking for the startup log line:
 * a Guice {@code @Provides} method is <strong>lazy</strong>. Nothing is built
 * until something asks for it, and Play's development mode loads the
 * application on the first HTTP request rather than at {@code sbt run}. So the
 * supervisor starts when the first page is opened, not when the server
 * starts.</p>
 *
 * @author Vedant Patel
 */
public class Module extends AbstractModule {

    /**
     * Starts the supervisor actor and makes it injectable.
     *
     * <p>The three analysers are the Delivery 1 classes, unchanged and still
     * {@code @Singleton}. Guice builds them, this method hands them to the
     * supervisor, and the supervisor hands each to its own child actor. That
     * chain is the whole bridge: three constructor arguments, no injection
     * into an actor anywhere.</p>
     *
     * @param actorSystem Play's classic ActorSystem, which owns every actor
     * @param readability the readability analyser (individual part, Vedant Patel)
     * @param sentiment   the sentiment analyser (individual part, Vatsal Raviya)
     * @param statistics  the statistics analyser (individual part, Om Patel)
     * @param authors     the author analyser (individual part, Jeyasurya Chandrasekaran)
     * @return a reference to the single supervisor actor
     */
    @Provides
    @Singleton
    public ActorRef<SupervisorActor.Command> supervisor(ActorSystem actorSystem,
                                                        ReadabilityAnalyzer readability,
                                                        SentimentAnalyzer sentiment,
                                                        StatisticsAnalyzer statistics,
                                                        AuthorAnalyzer authors) {
        return Adapter.spawn(actorSystem,
                SupervisorActor.create(readability, sentiment, statistics, authors),
                "supervisor");
    }
}

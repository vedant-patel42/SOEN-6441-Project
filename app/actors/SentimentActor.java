package actors;

import models.Post;
import models.Sentiment;
import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;
import services.analysis.SentimentAnalyzer;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The sentiment analysis (task 4.3 b), as a Pekko actor.
 *
 * <p>This is the individual-part deliverable for Delivery 2: "create a new
 * Pekko Actor to perform the same operation as defined in Delivery #1" with
 * "the appropriate message classes". The actor is the reactive wrapper; the
 * sentiment logic is unchanged.</p>
 *
 * <p><strong>None of the sentiment logic lives here.</strong> The happy/sad
 * word, emoji and emoticon lists, the 70% rule, the two-token minimum and the
 * majority-based overall all stay in {@link SentimentAnalyzer}, with the tests
 * that already cover them. This class does three things only: unwrap a message,
 * call that analyser, wrap the answer. The analysis did not have to be
 * rewritten to become reactive because Delivery 1 kept {@link SentimentAnalyzer}
 * a plain class, free of Play, HTTP and any notion of where a post came from.</p>
 *
 * <p>The actor is <strong>stateless</strong>: it holds only its analyser and
 * remembers nothing between messages, so a single instance can serve every
 * connected user. The per-user state (search history) lives in
 * {@link UserActor}.</p>
 *
 * <p>Parts of this class were generated with assistance from Claude (Anthropic),
 * using the prompt: "wrap the Delivery 1 SentimentAnalyzer in a Pekko Typed
 * actor with Analyze/Result message classes, mirroring ReadabilityActor."
 * Reviewed and adapted by the author.</p>
 *
 * @author Vatsal Raviya
 */
public class SentimentActor extends AbstractBehavior<SentimentActor.Command> {

    /** Everything this actor accepts. */
    public interface Command {
    }

    /**
     * Asks for the sentiment of a set of posts.
     *
     * <p>The hashtag is carried so a reply can be matched to the search that
     * asked for it: replies arrive asynchronously, and by the time one comes
     * back the user may have searched for something else, so a late answer for
     * {@code #java} must not be rendered under {@code #python}.</p>
     */
    public static final class Analyze implements Command {

        /** The hashtag these posts came from, echoed back for correlation. */
        public final String hashtag;

        /** The posts to classify. */
        public final List<Post> posts;

        /** Where the {@link Result} should be sent. */
        public final ActorRef<Result> replyTo;

        /**
         * Creates an analysis request.
         *
         * @param hashtag the hashtag the posts came from
         * @param posts   the posts to classify; may be {@code null} or empty
         * @param replyTo the actor that should receive the {@link Result}
         * @author Vatsal Raviya
         */
        public Analyze(String hashtag, List<Post> posts, ActorRef<Result> replyTo) {
            this.hashtag = hashtag;
            this.posts = posts;
            this.replyTo = replyTo;
        }
    }

    /**
     * The answer to an {@link Analyze}.
     *
     * <p>It is this actor's own reply type, not a {@link UserActor} command, so
     * the actor carries no dependency on its caller and can be tested alone.
     * The two fields mirror what Delivery 1 showed on the search page: one
     * overall sentiment for the search, and one sentiment per post.</p>
     */
    public static final class Result {

        /** The hashtag from the request, so the caller can correlate. */
        public final String hashtag;

        /** The overall sentiment of all the posts (the majority). */
        public final Sentiment overall;

        /** One sentiment per post, keyed by Mastodon status id. */
        public final Map<String, Sentiment> perPost;

        /**
         * Creates a result.
         *
         * @param hashtag the hashtag from the request
         * @param overall the overall sentiment; {@code null} becomes NEUTRAL
         * @param perPost sentiment per post id; defensively copied, {@code null}
         *                becomes empty
         * @author Vatsal Raviya
         */
        public Result(String hashtag, Sentiment overall, Map<String, Sentiment> perPost) {
            this.hashtag = (hashtag == null) ? "" : hashtag;
            this.overall = (overall == null) ? Sentiment.NEUTRAL : overall;
            this.perPost = (perPost == null)
                    ? Collections.emptyMap()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(perPost));
        }

        /**
         * Looks a post's sentiment up by id.
         *
         * <p>Returns {@link Sentiment#NEUTRAL} rather than {@code null} for an
         * unknown id, so no caller and no template needs a null check.</p>
         *
         * @param postId Mastodon status id
         * @return that post's sentiment, or {@link Sentiment#NEUTRAL}
         * @author Vatsal Raviya
         */
        public Sentiment sentimentOf(String postId) {
            return perPost.getOrDefault(postId, Sentiment.NEUTRAL);
        }
    }

    /** Does the actual work. Passed in rather than constructed here. */
    private final SentimentAnalyzer analyzer;

    /**
     * Returns the behaviour to spawn.
     *
     * <p>The analyser is passed in because Guice cannot inject into an actor
     * (actors are created by Pekko, not the container), and because passing it
     * lets a test supply its own instance.</p>
     *
     * @param analyzer the sentiment analyser to delegate to
     * @return a behaviour handling {@link Command}
     * @author Vatsal Raviya
     */
    public static Behavior<Command> create(SentimentAnalyzer analyzer) {
        return Behaviors.setup(context -> new SentimentActor(context, analyzer));
    }

    /**
     * Private: spawned through {@link #create}, never constructed directly.
     *
     * @param context  this actor's context
     * @param analyzer the sentiment analyser to delegate to
     * @author Vatsal Raviya
     */
    private SentimentActor(ActorContext<Command> context, SentimentAnalyzer analyzer) {
        super(context);
        this.analyzer = Objects.requireNonNull(analyzer, "analyzer must not be null");
    }

    /**
     * Maps each message type to its handler.
     *
     * @return this actor's receive table
     * @author Vatsal Raviya
     */
    @Override
    public Receive<Command> createReceive() {
        return newReceiveBuilder()
                .onMessage(Analyze.class, this::onAnalyze)
                .build();
    }

    /**
     * Classifies the posts and replies.
     *
     * <p>A {@code null} or empty post list is answered rather than rejected:
     * the caller gets a {@link Result} whose overall is
     * {@link Sentiment#NEUTRAL} and whose map is empty, so a caller waiting on a
     * reply never hangs. {@code null} entries inside the list are skipped.</p>
     *
     * @param message the request
     * @return {@code this}; the actor is stateless and its behaviour never changes
     * @author Vatsal Raviya
     */
    private Behavior<Command> onAnalyze(Analyze message) {
        List<Post> posts = (message.posts == null)
                ? Collections.emptyList()
                : message.posts;

        Map<String, Sentiment> perPost = new LinkedHashMap<>();
        for (Post post : posts) {
            if (post != null) {
                perPost.put(post.getId(), analyzer.classify(post));
            }
        }

        Sentiment overall = analyzer.overallSentiment(posts);

        message.replyTo.tell(new Result(message.hashtag, overall, perPost));
        return this;
    }
}

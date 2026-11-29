package actors;

import models.Post;
import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;
import services.analysis.ReadabilityAnalyzer;
import services.analysis.ReadabilityScore;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The readability analysis, as a Pekko actor.
 *
 * <p>This is the individual-part deliverable for Delivery 2: "create a new
 * Pekko Actor to perform the same operation as defined in Delivery #1" with
 * "the appropriate message classes".</p>
 *
 * <p><strong>None of the readability logic lives here.</strong> The Flesch
 * formulas, the syllable heuristic, the sentence counting and the
 * join-rather-average decision all stay in {@link ReadabilityAnalyzer}, with
 * the 55 tests that already cover them. This class does three things and
 * nothing else: unwrap a message, call that analyser, wrap the answer. That
 * division is the point of the step &mdash; the analysis did not have to be
 * rewritten to become reactive, because Delivery 1 kept it free of HTTP, Play
 * and any notion of where posts came from.</p>
 *
 * <p>The actor is <strong>stateless</strong>: it holds only its analyser and
 * remembers nothing between messages. So a single instance can serve every
 * connected user, which is why the guidelines ask for "a separate actor class
 * for each individual task" rather than one per user. The per-user state lives
 * in {@link UserActor}.</p>
 *
 * @author Vedant Patel
 */
public class ReadabilityActor extends AbstractBehavior<ReadabilityActor.Command> {

    /** Everything this actor accepts. */
    public interface Command {
    }

    /**
     * Asks for the readability of a set of posts.
     *
     * <p>Carries three things, and the first is easy to overlook: the hashtag
     * is included so a reply can be matched to the search that asked for it.
     * Replies arrive asynchronously, and by the time one comes back the user
     * may have searched for something else &mdash; without a correlation
     * field, a late answer for {@code #java} could be rendered under
     * {@code #python}. {@link UserActor} checks it in step 6.</p>
     */
    public static final class Analyze implements Command {

        /** The hashtag these posts came from, echoed back for correlation. */
        public final String hashtag;

        /** The posts to score. Immutable, so safe to send across threads. */
        public final List<Post> posts;

        /** Where the {@link Result} should be sent. */
        public final ActorRef<Result> replyTo;

        /**
         * Creates an analysis request.
         *
         * @param hashtag the hashtag the posts came from
         * @param posts   the posts to score; may be {@code null} or empty
         * @param replyTo the actor that should receive the {@link Result}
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
     * <p>It does <em>not</em> implement {@link Command}, nor
     * {@code UserActor.Command}. A reply belongs to the protocol of whoever
     * receives it, and making it part of {@code UserActor}'s protocol would
     * point this actor at its caller &mdash; a dependency in the wrong
     * direction, and one that would stop this actor being reused or tested on
     * its own. {@code UserActor} adapts it into its own command type instead.</p>
     *
     * <p>The two fields mirror exactly what Delivery 1's
     * {@code MawaController.viewModel} produced, so the rendering side needs no
     * new concepts.</p>
     */
    public static final class Result {

        /** The hashtag from the request, so the caller can correlate. */
        public final String hashtag;

        /** One score for all the posts' text joined together. */
        public final ReadabilityScore overview;

        /** A score per post, keyed by Mastodon status id. */
        public final Map<String, ReadabilityScore> perPost;

        /**
         * Creates a result.
         *
         * @param hashtag  the hashtag from the request
         * @param overview the score for all the text together
         * @param perPost  score per post id; defensively copied
         */
        public Result(String hashtag,
                      ReadabilityScore overview,
                      Map<String, ReadabilityScore> perPost) {
            this.hashtag = (hashtag == null) ? "" : hashtag;
            this.overview = (overview == null) ? ReadabilityScore.EMPTY : overview;
            this.perPost = (perPost == null)
                    ? Collections.emptyMap()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(perPost));
        }

        /**
         * Looks a post's score up by id.
         *
         * <p>Returns {@link ReadabilityScore#EMPTY} rather than {@code null}
         * for an unknown id, so no caller and no template needs a null check
         * &mdash; the same contract as {@code SearchViewModel.readabilityOf}
         * in Delivery 1.</p>
         *
         * @param postId Mastodon status id
         * @return that post's score, or {@link ReadabilityScore#EMPTY}
         */
        public ReadabilityScore scoreOf(String postId) {
            return perPost.getOrDefault(postId, ReadabilityScore.EMPTY);
        }
    }

    /** Does the actual work. Injected rather than constructed here. */
    private final ReadabilityAnalyzer analyzer;

    /**
     * Returns the behaviour to spawn.
     *
     * <p>The analyser is passed in rather than created inside, for two
     * reasons. Guice cannot inject into an actor &mdash; actors are created by
     * Pekko, not by the container &mdash; so the dependency has to arrive
     * through the behaviour. And passing it means a test can supply its own
     * instance, which is what keeps this actor testable without an
     * application running.</p>
     *
     * @param analyzer the readability analyser to delegate to
     * @return a behaviour handling {@link Command}
     */
    public static Behavior<Command> create(ReadabilityAnalyzer analyzer) {
        return Behaviors.setup(context -> new ReadabilityActor(context, analyzer));
    }

    /**
     * Private: spawned through {@link #create}, never constructed directly.
     *
     * @param context  this actor's context
     * @param analyzer the readability analyser to delegate to
     */
    private ReadabilityActor(ActorContext<Command> context, ReadabilityAnalyzer analyzer) {
        super(context);
        this.analyzer = Objects.requireNonNull(analyzer, "analyzer must not be null");
    }

    /**
     * Maps each message type to its handler.
     *
     * @return this actor's receive table
     */
    @Override
    public Receive<Command> createReceive() {
        return newReceiveBuilder()
                .onMessage(Analyze.class, this::onAnalyze)
                .build();
    }

    /**
     * Scores the posts and replies.
     *
     * <p>A {@code null} or empty post list is answered rather than rejected:
     * the caller gets a {@link Result} whose overview is
     * {@link ReadabilityScore#EMPTY} and whose map is empty. That matters
     * because the first message of a connection may well carry nothing &mdash;
     * a hashtag with no posts yet &mdash; and a caller waiting on a reply that
     * never comes would hang until its ask timed out.</p>
     *
     * @param message the request
     * @return {@code this}; the actor is stateless and its behaviour never
     *         changes
     */
    private Behavior<Command> onAnalyze(Analyze message) {
        List<Post> posts = (message.posts == null)
                ? Collections.emptyList()
                : message.posts;

        Map<String, ReadabilityScore> perPost = new LinkedHashMap<>();
        for (Post post : posts) {
            if (post != null) {
                perPost.put(post.getId(), analyzer.analyzePost(post));
            }
        }

        ReadabilityScore overview = analyzer.analyzeOverview(posts);

        message.replyTo.tell(new Result(message.hashtag, overview, perPost));
        return this;
    }
}

package actors;

import models.Post;
import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;
import org.apache.pekko.actor.typed.javadsl.TimerScheduler;
import services.MastodonService;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * One actor per WebSocket connection: the user's session.
 *
 * <p>This is the actor Delivery 2's coding guidelines call for &mdash; "one
 * actor instance for each user (WebSocket connection)" holding "the user's
 * information, like the search history". It now does the real work of the
 * delivery:</p>
 *
 * <ul>
 *   <li>on a new search, fetches and pushes the <strong>ten latest</strong>
 *       posts immediately, as section 4 requires;</li>
 *   <li>then polls on a timer and pushes <strong>only genuinely new</strong>
 *       posts, which is the server push the deliverable is about;</li>
 *   <li>de-duplicates by Mastodon status id, which section 4 asks for
 *       explicitly;</li>
 *   <li>keeps this user's search history, and nobody else's;</li>
 *   <li>sends what is on screen to the three analysis actors and pushes their
 *       results down the same socket.</li>
 * </ul>
 *
 * <p>It computes nothing itself. Readability, sentiment and statistics each
 * live in their own actor, owned by {@link SupervisorActor}, which is what the
 * guidelines mean by "a separate actor class for each individual task". This
 * actor orchestrates: it fetches, filters, dispatches and serialises.</p>
 *
 * <h2>Why none of this needs a lock</h2>
 *
 * <p>Three different sources send into this actor: the browser, the timer, and
 * the completion of an asynchronous fetch. An actor processes its mailbox one
 * message at a time, so {@link #seenIds}, {@link #searchHistory} and
 * {@link #currentHashtag} are only ever touched by one thread at a time even
 * though three threads cause the messages. That is the reason the state lives
 * here rather than in a shared service with a {@code synchronized} block
 * around it, as {@code SearchCache} needs.</p>
 *
 * <h2>Why the fetch result arrives as a message</h2>
 *
 * <p>{@link MastodonService#fetchNewerThan} returns a
 * {@code CompletionStage}, which completes on some other thread. Touching
 * actor state from that callback would reintroduce exactly the data race the
 * actor model removes. {@link ActorContext#pipeToSelf} converts the
 * completion into an ordinary message delivered to this mailbox, so the result
 * is handled in the actor's own turn. Every asynchronous result in this class
 * goes through it.</p>
 *
 * @author Vedant Patel
 */
public class UserActor extends AbstractBehavior<UserActor.Command> {

    /** Everything this actor accepts. */
    public interface Command {
    }

    /** Text that arrived from the browser: a hashtag to watch. */
    public static final class FromClient implements Command {

        /** The raw text the browser sent. */
        public final String text;

        /**
         * Wraps text from the browser.
         *
         * @param text the raw text received
         */
        public FromClient(String text) {
            this.text = text;
        }
    }

    /** Sent by this actor's own timer; triggers a refresh. */
    public static final class Tick implements Command {

        /** The only instance; the message carries no data. */
        public static final Tick INSTANCE = new Tick();

        private Tick() {
        }
    }

    /**
     * The supervisor's reply, wrapped so it fits this actor's protocol.
     *
     * <p>This is the shape every cross-actor reply takes here, and it is worth
     * understanding because it is unavoidable in Typed. An actor accepts
     * exactly one message type. {@link SupervisorActor} replies with a
     * {@code TaskActors}, which does not implement {@link Command}, so it
     * cannot be delivered here directly. {@code context.messageAdapter} creates
     * a throwaway {@code ActorRef<TaskActors>} that wraps whatever it receives
     * in one of these and forwards it. The alternative &mdash; making
     * {@code TaskActors} implement {@code UserActor.Command} &mdash; would tie
     * the supervisor's protocol to this one actor and make it unusable from
     * anywhere else.</p>
     */
    static final class GotTaskActors implements Command {

        /** The three analysis actors. */
        final SupervisorActor.TaskActors actors;

        GotTaskActors(SupervisorActor.TaskActors actors) {
            this.actors = actors;
        }
    }

    /** A readability result, wrapped (individual part, Vedant Patel). */
    static final class GotReadability implements Command {

        /** The result. */
        final ReadabilityActor.Result result;

        GotReadability(ReadabilityActor.Result result) {
            this.result = result;
        }
    }

    /** A sentiment result, wrapped (individual part, Vatsal Raviya). */
    static final class GotSentiment implements Command {

        /** The result. */
        final SentimentActor.Result result;

        GotSentiment(SentimentActor.Result result) {
            this.result = result;
        }
    }

    /** A statistics result, wrapped (individual part, Om Patel). */
    static final class GotStatistics implements Command {

        /** The result. */
        final StatisticsMessages.StatisticsResult result;

        GotStatistics(StatisticsMessages.StatisticsResult result) {
            this.result = result;
        }
    }

    /** A word-frequency result, wrapped (individual part, Ajita Jane Antony Vincent). */
    static final class GotWordStats implements Command {
        /** The result. */
        final WordStatsMessages.WordStatsResult result;

        GotWordStats(WordStatsMessages.WordStatsResult result) {
            this.result = result;
        }
    }

    /** An author analysis result, wrapped (individual part, Jeyasurya Chandrasekaran). */
    static final class GotAuthors implements Command {

        /** The result. */
        final AuthorMessages.AuthorsResult result;

        GotAuthors(AuthorMessages.AuthorsResult result) {
            this.result = result;
        }
    }

    /** The WebSocket closed, so this actor should stop. */
    public static final class Stop implements Command {

        /** The only instance. */
        public static final Stop INSTANCE = new Stop();

        private Stop() {
        }
    }

    /**
     * An internal message carrying the outcome of a fetch.
     *
     * <p>Package-private rather than public: it is produced only by
     * {@code pipeToSelf} inside this class, and nothing outside should be able
     * to fabricate one. The tests live in the same package and can therefore
     * still see it.</p>
     */
    static final class PostsFetched implements Command {

        /** Which hashtag the fetch was for, so a stale reply can be ignored. */
        final String hashtag;

        /** What came back, newest first. Never {@code null}. */
        final List<Post> posts;

        /** True when this was the first fetch for a newly chosen hashtag. */
        final boolean initial;

        /** Non-null when the fetch failed. */
        final Throwable failure;

        PostsFetched(String hashtag, List<Post> posts, boolean initial, Throwable failure) {
            this.hashtag = hashtag;
            this.posts = (posts == null) ? Collections.emptyList() : posts;
            this.initial = initial;
            this.failure = failure;
        }
    }

    /**
     * How many posts the first push carries.
     *
     * <p>Section 4: "immediately populate the 10 latest results". Delivery 1
     * paged forty at a time; this is a different number on purpose.</p>
     */
    public static final int INITIAL_POST_COUNT = 10;

    /** How often the refresh timer fires. */
    public static final Duration REFRESH_INTERVAL = Duration.ofSeconds(5);

    /** Identifies the timer so it can be cancelled or replaced by key. */
    private static final String REFRESH_TIMER_KEY = "refresh";

    /**
     * Accepted hashtags: letters, digits and underscore.
     *
     * <p>Mirrors {@code MawaController.VALID_HASHTAG}. Duplicated rather than
     * shared because the controller's copy is private and widening it would
     * mean editing a file three other people are working in two days before
     * the deadline.</p>
     */
    private static final Pattern VALID_HASHTAG = Pattern.compile("[\\p{L}\\p{N}_]+");

    /** The far end of the WebSocket. Anything told to this reaches the browser. */
    private final ActorRef<String> socketOut;

    /** Where posts come from. The same service the HTTP controller uses. */
    private final MastodonService service;

    /** The hashtag currently being watched; empty before the first search. */
    private String currentHashtag = "";

    /**
     * Status ids already sent to this browser.
     *
     * <p>This is the de-duplication section 4 requires. A refresh can return a
     * post that was already on screen &mdash; two requests a moment apart
     * commonly overlap &mdash; and without this the same post would be
     * appended twice.</p>
     */
    private final Set<String> seenIds = new LinkedHashSet<>();

    /** The newest status id seen, used as the {@code min_id} for refreshes. */
    private String newestSeenId = "";

    /** This user's search history, most recent first. Per-connection state. */
    private final List<String> searchHistory = new ArrayList<>();

    /**
     * Every post on this browser's screen, in arrival order.
     *
     * <p>Kept in addition to {@link #seenIds} because the three analyses are
     * computed over <em>everything displayed</em>, not over the one or two
     * posts that arrived in the last refresh. A statistics panel reading
     * "1 post, 1 positive" after each tick would be arithmetically correct and
     * useless.</p>
     */
    private final List<Post> displayed = new ArrayList<>();

    /**
     * The three analysis actors, or {@code null} until the supervisor replies.
     *
     * <p>Null for a few milliseconds after startup, which is why every use is
     * guarded. Posts that arrive in that window are still displayed; only the
     * analysis panels wait, and the next refresh fills them.</p>
     */
    private SupervisorActor.TaskActors tasks;

    /** Where the readability actor should send its reply. */
    private final ActorRef<ReadabilityActor.Result> readabilityReplyTo;

    /** Where the sentiment actor should send its reply. */
    private final ActorRef<SentimentActor.Result> sentimentReplyTo;

    /** Where the statistics actor should send its reply. */
    private final ActorRef<StatisticsMessages.StatisticsResult> statisticsReplyTo;

    /** Where the author analysis actor should send its reply. */
    private final ActorRef<AuthorMessages.AuthorsResult> authorsReplyTo;

    /** Where the word-frequency actor should send its reply. */
    private final ActorRef<WordStatsMessages.WordStatsResult> wordStatsReplyTo;

    /**
     * Returns the behaviour to spawn for one WebSocket connection.
     *
     * @param socketOut  where to send text so the browser receives it
     * @param service    the Mastodon service to fetch posts through
     * @param supervisor the supervisor to ask for the analysis actors
     * @return a behaviour handling {@link Command}
     */
    public static Behavior<Command> create(ActorRef<String> socketOut,
                                           MastodonService service,
                                           ActorRef<SupervisorActor.Command> supervisor) {
        return create(socketOut, service, supervisor, REFRESH_INTERVAL);
    }

    /**
     * As {@link #create(ActorRef, MastodonService)}, but with the refresh
     * interval supplied.
     *
     * <p>For the tests: a repeating timer can only be observed by letting real
     * time pass, so tests pass a few milliseconds rather than idling for five
     * seconds per assertion.</p>
     *
     * @param socketOut       where to send text so the browser receives it
     * @param service         the Mastodon service to fetch posts through
     * @param supervisor      the supervisor to ask for the analysis actors
     * @param refreshInterval how often to poll for new posts
     * @return a behaviour handling {@link Command}
     */
    public static Behavior<Command> create(ActorRef<String> socketOut,
                                           MastodonService service,
                                           ActorRef<SupervisorActor.Command> supervisor,
                                           Duration refreshInterval) {
        return Behaviors.setup(context ->
                Behaviors.withTimers(timers -> new UserActor(
                        context, timers, socketOut, service, supervisor, refreshInterval)));
    }

    /**
     * Private: spawned through {@link #create}, never constructed directly.
     *
     * @param context         this actor's context
     * @param timers          scheduler tied to this actor's lifecycle
     * @param socketOut       the browser end of the WebSocket
     * @param service         the Mastodon service to fetch posts through
     * @param supervisor      the supervisor to ask for the analysis actors
     * @param refreshInterval how often to poll for new posts
     */
    private UserActor(ActorContext<Command> context,
                      TimerScheduler<Command> timers,
                      ActorRef<String> socketOut,
                      MastodonService service,
                      ActorRef<SupervisorActor.Command> supervisor,
                      Duration refreshInterval) {
        super(context);
        this.socketOut = socketOut;
        this.service = Objects.requireNonNull(service, "service must not be null");
        Objects.requireNonNull(supervisor, "supervisor must not be null");

        // The adapters are created once, here, and never inside a handler.
        // Each one is a real child actor; creating them per message would leak
        // one adapter per analysis for as long as the connection lasts.
        this.readabilityReplyTo =
                context.messageAdapter(ReadabilityActor.Result.class, GotReadability::new);
        this.sentimentReplyTo =
                context.messageAdapter(SentimentActor.Result.class, GotSentiment::new);
        this.statisticsReplyTo = context.messageAdapter(
                StatisticsMessages.StatisticsResult.class, GotStatistics::new);
        this.authorsReplyTo =
                context.messageAdapter(AuthorMessages.AuthorsResult.class, GotAuthors::new);
        this.wordStatsReplyTo = context.messageAdapter(
                WordStatsMessages.WordStatsResult.class, GotWordStats::new);

        // Asked for once, on connection, rather than passed in at
        // construction: a task actor that the supervisor has restarted is
        // picked up by whatever asks next, and this actor holds a reference
        // that stays valid across a restart anyway.
        supervisor.tell(new SupervisorActor.GetTaskActors(
                context.messageAdapter(SupervisorActor.TaskActors.class, GotTaskActors::new)));

        timers.startTimerAtFixedRate(REFRESH_TIMER_KEY, Tick.INSTANCE, refreshInterval);

        socketOut.tell(PostJson.notice("Connected. Enter a hashtag to watch."));
        context.getLog().info("UserActor started for connection {}",
                context.getSelf().path().name());
    }

    /**
     * Maps each message type to its handler.
     *
     * @return this actor's receive table
     */
    @Override
    public Receive<Command> createReceive() {
        return newReceiveBuilder()
                .onMessage(FromClient.class, this::onFromClient)
                .onMessage(Tick.class, this::onTick)
                .onMessage(PostsFetched.class, this::onPostsFetched)
                .onMessage(GotTaskActors.class, this::onGotTaskActors)
                .onMessage(GotReadability.class, this::onGotReadability)
                .onMessage(GotSentiment.class, this::onGotSentiment)
                .onMessage(GotStatistics.class, this::onGotStatistics)
                .onMessage(GotAuthors.class, this::onGotAuthors)
                .onMessage(GotWordStats.class, this::onGotWordStats)
                .onMessage(Stop.class, this::onStop)
                .build();
    }

    /**
     * Starts watching a new hashtag.
     *
     * <p>Everything about the previous search is discarded: the seen ids, the
     * cursor, and what is on screen. Keeping the seen ids would mean a post
     * that appeared under the old hashtag would be silently skipped under the
     * new one.</p>
     *
     * @param message the text from the browser
     * @return {@code this}; the behaviour is unchanged
     */
    private Behavior<Command> onFromClient(FromClient message) {
        String hashtag = normalize(message.text);

        if (hashtag.isEmpty()) {
            socketOut.tell(PostJson.notice("Please enter a hashtag."));
            return this;
        }
        if (!VALID_HASHTAG.matcher(hashtag).matches()) {
            socketOut.tell(PostJson.notice(
                    "Please enter a valid hashtag: letters, digits or underscores, without #."));
            return this;
        }

        currentHashtag = hashtag;
        seenIds.clear();
        newestSeenId = "";
        displayed.clear();

        searchHistory.remove(hashtag);
        searchHistory.add(0, hashtag);
        socketOut.tell(PostJson.history(Collections.unmodifiableList(searchHistory)));

        getContext().getLog().info("Connection {} now watching #{}",
                getContext().getSelf().path().name(), hashtag);

        fetch(hashtag, true);
        return this;
    }

    /**
     * Polls for posts newer than the newest one already sent.
     *
     * <p>Does nothing before the first search: there is no hashtag to poll,
     * and firing a request for an empty one would be an error the user never
     * asked for.</p>
     *
     * @param message the tick (carries nothing)
     * @return {@code this}; the behaviour is unchanged
     */
    private Behavior<Command> onTick(Tick message) {
        if (!currentHashtag.isEmpty()) {
            fetch(currentHashtag, false);
        }
        return this;
    }

    /**
     * Handles a completed fetch: filters, records and pushes.
     *
     * @param message the outcome of a fetch
     * @return {@code this}; the behaviour is unchanged
     */
    private Behavior<Command> onPostsFetched(PostsFetched message) {
        // A reply for a hashtag the user has since moved away from is dropped.
        // Without this check a slow response for the previous search would be
        // rendered under the current one.
        if (!message.hashtag.equals(currentHashtag)) {
            return this;
        }

        if (message.failure != null) {
            socketOut.tell(PostJson.notice(
                    "Could not reach Mastodon. Still trying."));
            getContext().getLog().warn("Fetch for #{} failed: {}",
                    message.hashtag, message.failure.toString());
            return this;
        }

        List<Post> fresh = new ArrayList<>();
        for (Post post : message.posts) {
            if (post != null && seenIds.add(post.getId())) {
                fresh.add(post);
            }
        }

        if (!message.posts.isEmpty()) {
            newestSeenId = message.posts.get(0).getId();
        }

        if (message.initial) {
            List<Post> latest = new ArrayList<>(
                    fresh.subList(0, Math.min(INITIAL_POST_COUNT, fresh.size())));
            displayed.addAll(latest);
            socketOut.tell(PostJson.posts(message.hashtag, latest, false));
            analyse(message.hashtag);
            return this;
        }

        if (!fresh.isEmpty()) {
            displayed.addAll(0, fresh);
            socketOut.tell(PostJson.posts(message.hashtag, fresh, true));
            getContext().getLog().info("Pushed {} new post(s) for #{}",
                    fresh.size(), message.hashtag);
            analyse(message.hashtag);
        }
        return this;
    }

    /**
     * Records the analysis actors and analyses whatever is already on screen.
     *
     * <p>The second half matters when the supervisor's reply loses the race
     * against the first fetch: without it, the panels would stay empty until
     * the next post arrived, which on a quiet hashtag could be minutes.</p>
     *
     * @param message the supervisor's reply
     * @return {@code this}; the behaviour is unchanged
     */
    private Behavior<Command> onGotTaskActors(GotTaskActors message) {
        tasks = message.actors;
        getContext().getLog().debug("Connection {} received the task actors",
                getContext().getSelf().path().name());

        if (!currentHashtag.isEmpty() && !displayed.isEmpty()) {
            analyse(currentHashtag);
        }
        return this;
    }

    /**
     * Pushes a readability result (individual part, Vedant Patel).
     *
     * @param message the wrapped result
     * @return {@code this}; the behaviour is unchanged
     */
    private Behavior<Command> onGotReadability(GotReadability message) {
        if (message.result.hashtag.equals(currentHashtag)) {
            socketOut.tell(PostJson.readability(message.result));
        }
        return this;
    }

    /**
     * Pushes a sentiment result (individual part, Vatsal Raviya).
     *
     * @param message the wrapped result
     * @return {@code this}; the behaviour is unchanged
     */
    private Behavior<Command> onGotSentiment(GotSentiment message) {
        if (message.result.hashtag.equals(currentHashtag)) {
            socketOut.tell(PostJson.sentiment(message.result));
        }
        return this;
    }

    /**
     * Pushes a statistics result (individual part, Om Patel).
     *
     * <p>Serialised by {@code StatisticsJson} rather than {@code PostJson},
     * because its author wrote that class for exactly this message.</p>
     *
     * @param message the wrapped result
     * @return {@code this}; the behaviour is unchanged
     */
    private Behavior<Command> onGotStatistics(GotStatistics message) {
        if (message.result.hashtag().equals(currentHashtag)) {
            socketOut.tell(StatisticsJson.toJson(message.result));
        }
        return this;
    }

    /**
     * Pushes an author analysis result (individual part, Jeyasurya
     * Chandrasekaran).
     *
     * <p>A result for a hashtag the user has since moved away from is dropped,
     * like every other analysis result.</p>
     *
     * @param message the wrapped result
     * @return {@code this}; the behaviour is unchanged
     */
    private Behavior<Command> onGotAuthors(GotAuthors message) {
        if (message.result.hashtag().equals(currentHashtag)) {
            socketOut.tell(AuthorJson.toJson(message.result));
        }
        return this;
    }

    /**
     * Pushes the word-frequency result to the browser for the active hashtag.
     *(individual part, Ajita Jane Antony Vincent).
     * @param message wrapped word-frequency result
     * @return current behaviour
     */
    private Behavior<Command> onGotWordStats(GotWordStats message) {
        if (message.result.hashtag().equals(currentHashtag)) {
            socketOut.tell(WordStatsJson.toJson(message.result));
        }
        return this;
    }

    /**
     * Sends everything on screen to all the analysis actors.
     *
     * <p>Three messages, no waiting. Each actor replies when it is done and the
     * reply arrives here as an ordinary message, so a slow analysis delays its
     * own panel and nothing else. That is the property a single synchronous
     * pass through three analysers would not have.</p>
     *
     * <p>The three panels can therefore be momentarily inconsistent with each
     * other, which is correct for a live feed: a panel that is one tick behind
     * is better than three panels that wait for the slowest.</p>
     *
     * @param hashtag the hashtag the posts belong to, echoed back in the reply
     */
    private void analyse(String hashtag) {
        if (tasks == null) {
            return;
        }
        List<Post> snapshot = new ArrayList<>(displayed);

        tasks.readability.tell(new ReadabilityActor.Analyze(
                hashtag, snapshot, readabilityReplyTo));
        tasks.sentiment.tell(new SentimentActor.Analyze(
                hashtag, snapshot, sentimentReplyTo));
        tasks.statistics.tell(new StatisticsMessages.ComputeStatistics(
                hashtag, snapshot, statisticsReplyTo));
        tasks.authors.tell(new AuthorMessages.AnalyzeAuthors(
                hashtag, snapshot, authorsReplyTo));
        // Keep the four-actor TaskActors constructor compatible with existing tests.
        if (tasks.wordStats != null) {
            tasks.wordStats.tell(new WordStatsMessages.ComputeWordStats(
                    hashtag, snapshot, wordStatsReplyTo));
        }
    }

    /**
     * Stops this actor, and with it its timer.
     *
     * @param message the stop signal
     * @return {@link Behaviors#stopped()}
     */
    private Behavior<Command> onStop(Stop message) {
        getContext().getLog().info("UserActor stopping for connection {}",
                getContext().getSelf().path().name());
        return Behaviors.stopped();
    }

    /**
     * Issues a fetch and routes its outcome back into this mailbox.
     *
     * @param hashtag the hashtag to fetch
     * @param initial {@code true} for the first fetch after a new search
     */
    private void fetch(String hashtag, boolean initial) {
        getContext().pipeToSelf(
                service.fetchNewerThan(hashtag, initial ? "" : newestSeenId),
                (posts, failure) -> new PostsFetched(hashtag, posts, initial, failure));
    }

    /**
     * Trims and lower-cases a hashtag, and strips a leading {@code #}.
     *
     * <p>The {@code #} is a display convention rather than part of the tag, and
     * a user typing it is making an understandable mistake rather than a
     * malformed request &mdash; so unlike the HTTP controller, which rejects
     * it, this strips it and carries on.</p>
     *
     * @param raw the text the browser sent; may be {@code null}
     * @return the normalised hashtag, possibly empty
     */
    private static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        while (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1).trim();
        }
        return trimmed.toLowerCase(Locale.ROOT);
    }
}

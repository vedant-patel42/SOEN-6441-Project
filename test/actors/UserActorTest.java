package actors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import com.fasterxml.jackson.databind.JsonNode;
import models.AuthorStat;
import models.PageCursor;
import models.Post;
import models.PostStatistics;
import models.Sentiment;
import org.apache.pekko.actor.testkit.typed.javadsl.ActorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import play.libs.Json;
import services.MastodonService;
import services.analysis.ReadabilityScore;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.Map;
/**
 * Tests for {@link UserActor}.
 *
 * <p>These use the asynchronous {@link ActorTestKit} rather than the
 * synchronous {@code BehaviorTestKit}, and that is forced by what is being
 * tested. Two things here can only be observed by letting real time pass: the
 * refresh timer, and the {@code pipeToSelf} that brings a completed fetch back
 * into the mailbox. The synchronous kit runs a behaviour on the calling thread
 * and never advances a clock, so it can see neither.</p>
 *
 * <p>The {@link TestProbe} stands in for the WebSocket: the actor is given
 * {@code probe.getRef()} where production gives it the stream's actor
 * reference, so every assertion is on exactly the text the browser would have
 * received. {@link FakeService} stands in for Mastodon. Together they mean no
 * HTTP, no browser and no network are involved in any test in this class
 * &mdash; which is the point of injecting the service as an interface.</p>
 *
 * @author Vedant Patel
 */
public class UserActorTest {

    /** Interval used by the tests: short enough that the suite stays fast. */
    private static final Duration FAST_REFRESH = Duration.ofMillis(60);

    /** One ActorSystem for the whole class; starting one per test is wasteful. */
    private static ActorTestKit testKit;

    /** Starts the shared ActorSystem. */
    @BeforeClass
    public static void startActorSystem() {
        testKit = ActorTestKit.create();
    }

    /** Shuts the ActorSystem down so the build terminates cleanly. */
    @AfterClass
    public static void stopActorSystem() {
        testKit.shutdownTestKit();
    }

    /**
     * A {@link MastodonService} with no network in it.
     *
     * <p>Hand-written rather than a Mockito mock, for one reason: these tests
     * need the <em>sequence</em> of answers to differ &mdash; a first call that
     * returns a page and later calls that return new posts or nothing. That
     * reads more clearly as a queue of scripted replies than as a stack of
     * {@code thenReturn} chains, and it also lets a test count the calls to
     * prove the timer fired.</p>
     */
    private static final class FakeService implements MastodonService {

        /** Answers to give, in order; the last one repeats once exhausted. */
        private final List<CompletionStage<List<Post>>> replies = new ArrayList<>();

        /** How many times {@link #fetchNewerThan} has been called. */
        private final AtomicInteger calls = new AtomicInteger();

        /** The {@code sinceId} of the most recent call. */
        private volatile String lastSinceId = null;

        /** The hashtag of the most recent call. */
        private volatile String lastHashtag = null;

        /**
         * Adds posts as the next scripted answer.
         *
         * @param posts what that call should return
         * @return this, for chaining
         */
        FakeService returning(List<Post> posts) {
            replies.add(CompletableFuture.completedFuture(posts));
            return this;
        }

        /**
         * Adds a failure as the next scripted answer.
         *
         * @param cause what the stage should fail with
         * @return this, for chaining
         */
        FakeService failing(Throwable cause) {
            CompletableFuture<List<Post>> failed = new CompletableFuture<>();
            failed.completeExceptionally(cause);
            replies.add(failed);
            return this;
        }

        @Override
        public CompletionStage<List<Post>> fetchNewerThan(String hashtag, String sinceId) {
            lastHashtag = hashtag;
            lastSinceId = sinceId;
            int index = calls.getAndIncrement();
            if (replies.isEmpty()) {
                return CompletableFuture.completedFuture(Collections.emptyList());
            }
            return replies.get(Math.min(index, replies.size() - 1));
        }

        @Override
        public CompletionStage<List<Post>> search(String hashtag, PageCursor cursor) {
            return CompletableFuture.completedFuture(Collections.emptyList());
        }

        @Override
        public List<Post> cachedPostsFor(String hashtag) {
            return Collections.emptyList();
        }

        @Override
        public Optional<Post> cachedPost(String hashtag, String id) {
            return Optional.empty();
        }
    }

    /**
     * A supervisor that answers {@code GetTaskActors} with three given probes.
     *
     * <p>Written as an {@code AbstractBehavior} rather than a bare
     * {@code TestProbe} because a probe records messages without replying, and
     * the user actor is waiting for a reply. This stub is the smallest thing
     * that completes the handshake and then lets each test watch what the user
     * actor sends to each task actor.</p>
     */
    private static final class StubSupervisor
            extends AbstractBehavior<SupervisorActor.Command> {

        /** The references to hand back. */
        private final SupervisorActor.TaskActors actors;

        private StubSupervisor(ActorContext<SupervisorActor.Command> context,
                               SupervisorActor.TaskActors actors) {
            super(context);
            this.actors = actors;
        }

        /**
         * Creates the stub.
         *
         * @param actors the references to hand back on request
         * @return the behaviour
         */
        static Behavior<SupervisorActor.Command> create(SupervisorActor.TaskActors actors) {
            return Behaviors.setup(context -> new StubSupervisor(context, actors));
        }

        @Override
        public Receive<SupervisorActor.Command> createReceive() {
            return newReceiveBuilder()
                    .onMessage(SupervisorActor.GetTaskActors.class, message -> {
                        message.replyTo.tell(actors);
                        return this;
                    })
                    .build();
        }
    }

    /** The three task-actor probes plus the supervisor that hands them out. */
    private static final class Tasks {

        /** Receives what the user actor sends to the readability actor. */
        final TestProbe<ReadabilityActor.Command> readability = testKit.createTestProbe();

        /** Receives what the user actor sends to the sentiment actor. */
        final TestProbe<SentimentActor.Command> sentiment = testKit.createTestProbe();

        /** Receives what the user actor sends to the statistics actor. */
        final TestProbe<StatisticsMessages.Command> statistics = testKit.createTestProbe();

        /** Receives what the user actor sends to the author analysis actor. */
        final TestProbe<AuthorMessages.Command> authors = testKit.createTestProbe();

        /** The supervisor to give the user actor. */
        final ActorRef<SupervisorActor.Command> supervisor = testKit.spawn(
                StubSupervisor.create(new SupervisorActor.TaskActors(
                        readability.getRef(), sentiment.getRef(), statistics.getRef(),
                        authors.getRef())));
    }

    /**
     * Spawns a user actor with a supervisor whose replies nobody inspects.
     *
     * <p>Most tests here are about fetching, de-duplication and history, and
     * for those the analysis dispatch is noise. This keeps those tests reading
     * the way they did before the analyses existed.</p>
     *
     * @param socket  the probe standing in for the WebSocket
     * @param service the scripted service
     * @return the spawned actor
     */
    private static ActorRef<UserActor.Command> spawnUser(TestProbe<String> socket,
                                                         FakeService service) {
        return testKit.spawn(UserActor.create(
                socket.getRef(), service, new Tasks().supervisor, FAST_REFRESH));
    }

    /**
     * Builds a post with just enough in it to be serialised.
     *
     * @param id status id, which is also what de-duplication keys on
     * @return the post
     */
    private static Post post(String id) {
        return new Post(id, "someone", "Someone", Instant.EPOCH, "en",
                "The quick brown fox jumps over the lazy dog.",
                "https://example.com/" + id, "public");
    }

    /**
     * Builds a list of posts with the given ids, in order.
     *
     * @param ids the status ids
     * @return the posts
     */
    private static List<Post> posts(String... ids) {
        List<Post> list = new ArrayList<>();
        for (String id : ids) {
            list.add(post(id));
        }
        return list;
    }

    /**
     * Reads messages until one of the wanted type arrives.
     *
     * <p>Necessary because three independent senders feed this actor and the
     * order of a notice against a push is a matter of thread scheduling.
     * Asserting on position would make these tests fail intermittently, which
     * is worse than useless.</p>
     *
     * @param socket the probe standing in for the WebSocket
     * @param type   the {@code "type"} field being waited for
     * @return the parsed message
     */
    private static JsonNode awaitType(TestProbe<String> socket, String type) {
        for (int attempt = 0; attempt < 30; attempt++) {
            JsonNode node = Json.parse(socket.receiveMessage());
            if (type.equals(node.get("type").asText())) {
                return node;
            }
        }
        throw new AssertionError("no message of type " + type + " arrived");
    }

    /** Collects the {@code id} values out of a posts message. */
    private static List<String> idsOf(JsonNode postsMessage) {
        List<String> ids = new ArrayList<>();
        for (JsonNode item : postsMessage.get("posts")) {
            ids.add(item.get("id").asText());
        }
        return ids;
    }

    /** The browser is greeted at once, without waiting for anything. */
    @Test
    public void greetsTheBrowserAsSoonAsItStarts() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService();

        spawnUser(socket, service);

        JsonNode notice = awaitType(socket, PostJson.TYPE_NOTICE);
        assertTrue(notice.get("message").asText().contains("hashtag"));
    }

    /**
     * Section 4: a new search populates the page with the ten latest results
     * immediately.
     *
     * <p>Twelve posts are available; ten are pushed, and {@code append} is
     * false so the browser replaces whatever was on screen rather than adding
     * to it.</p>
     */
    @Test
    public void pushesTheTenLatestPostsOnANewSearch() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService().returning(
                posts("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12"));

        ActorRef<UserActor.Command> user = spawnUser(socket, service);
        user.tell(new UserActor.FromClient("java"));

        JsonNode message = awaitType(socket, PostJson.TYPE_POSTS);
        assertEquals("java", message.get("hashtag").asText());
        assertFalse(message.get("append").asBoolean());
        assertEquals(UserActor.INITIAL_POST_COUNT, idsOf(message).size());
        assertEquals("1", idsOf(message).get(0));
    }

    /** Fewer than ten available means fewer than ten pushed, not a failure. */
    @Test
    public void pushesWhatExistsWhenFewerThanTenAreAvailable() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService().returning(posts("1", "2", "3"));

        ActorRef<UserActor.Command> user = spawnUser(socket, service);
        user.tell(new UserActor.FromClient("java"));

        assertEquals(3, idsOf(awaitType(socket, PostJson.TYPE_POSTS)).size());
    }

    /**
     * Section 4: incoming results are de-duplicated.
     *
     * <p>The refresh returns one post that was already on screen and one that
     * was not. Only the new one is pushed, and it is marked {@code append} so
     * the browser adds rather than replaces.</p>
     */
    @Test
    public void pushesOnlyPostsItHasNotSentBefore() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService()
                .returning(posts("1", "2"))
                .returning(posts("3", "2"));

        ActorRef<UserActor.Command> user = spawnUser(socket, service);
        user.tell(new UserActor.FromClient("java"));

        JsonNode first = awaitType(socket, PostJson.TYPE_POSTS);
        assertEquals(2, idsOf(first).size());

        JsonNode second = awaitType(socket, PostJson.TYPE_POSTS);
        assertTrue(second.get("append").asBoolean());
        assertEquals(Collections.singletonList("3"), idsOf(second));
    }

    /**
     * The server pushes without being asked, which is the whole deliverable.
     *
     * <p>Only one message is ever sent to this actor from outside. The second
     * push happens because the actor's own timer fired, not because the browser
     * requested anything &mdash; that is the difference between server push
     * and the AJAX polling section 4 forbids.</p>
     */
    @Test
    public void refreshesOnItsOwnTimerWithoutBeingAsked() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService()
                .returning(posts("1"))
                .returning(posts("2"))
                .returning(posts("3"));

        ActorRef<UserActor.Command> user = spawnUser(socket, service);
        user.tell(new UserActor.FromClient("java"));

        assertEquals(Collections.singletonList("1"), idsOf(awaitType(socket, PostJson.TYPE_POSTS)));
        assertEquals(Collections.singletonList("2"), idsOf(awaitType(socket, PostJson.TYPE_POSTS)));
        assertEquals(Collections.singletonList("3"), idsOf(awaitType(socket, PostJson.TYPE_POSTS)));
    }

    /** A refresh that finds nothing new pushes nothing at all. */
    @Test
    public void staysSilentWhenARefreshFindsNothingNew() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService()
                .returning(posts("1"))
                .returning(Collections.emptyList());

        ActorRef<UserActor.Command> user = spawnUser(socket, service);
        user.tell(new UserActor.FromClient("java"));

        awaitType(socket, PostJson.TYPE_POSTS);
        socket.expectNoMessage(Duration.ofMillis(300));
    }

    /**
     * The refresh asks for posts newer than the newest one already seen.
     *
     * <p>The first call passes a blank {@code sinceId} because there is no
     * newest post yet; subsequent calls pass the id of the newest post pushed.
     * Without this the actor would re-fetch the whole page every few seconds
     * and rely entirely on de-duplication to hide it.</p>
     */
    @Test
    public void refreshesFromTheNewestPostItHasSeen() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService()
                .returning(posts("50", "49"))
                .returning(Collections.emptyList());

        ActorRef<UserActor.Command> user = spawnUser(socket, service);
        user.tell(new UserActor.FromClient("java"));

        awaitType(socket, PostJson.TYPE_POSTS);
        socket.expectNoMessage(Duration.ofMillis(300));

        assertEquals("java", service.lastHashtag);
        assertEquals("50", service.lastSinceId);
        assertTrue(service.calls.get() >= 2);
    }

    /**
     * The guidelines' per-user state: this connection's search history.
     *
     * <p>Most recent first, and a repeated hashtag moves to the front rather
     * than appearing twice.</p>
     */
    @Test
    public void keepsThisConnectionsSearchHistoryMostRecentFirst() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService().returning(posts("1"));

        ActorRef<UserActor.Command> user = spawnUser(socket, service);

        user.tell(new UserActor.FromClient("java"));
        assertEquals("[\"java\"]", awaitType(socket, PostJson.TYPE_HISTORY).get("hashtags").toString());

        user.tell(new UserActor.FromClient("scala"));
        assertEquals("[\"scala\",\"java\"]",
                awaitType(socket, PostJson.TYPE_HISTORY).get("hashtags").toString());

        user.tell(new UserActor.FromClient("java"));
        assertEquals("[\"java\",\"scala\"]",
                awaitType(socket, PostJson.TYPE_HISTORY).get("hashtags").toString());
    }

    /**
     * One actor per connection means one history per connection.
     *
     * <p>If the history were static or shared, the second actor would start
     * with the first one's hashtag in it.</p>
     */
    @Test
    public void eachConnectionHasItsOwnHistory() {
        TestProbe<String> firstSocket = testKit.createTestProbe();
        TestProbe<String> secondSocket = testKit.createTestProbe();

        ActorRef<UserActor.Command> first = spawnUser(firstSocket, new FakeService());
        ActorRef<UserActor.Command> second = spawnUser(secondSocket, new FakeService());

        first.tell(new UserActor.FromClient("java"));
        second.tell(new UserActor.FromClient("scala"));

        assertEquals("[\"java\"]",
                awaitType(firstSocket, PostJson.TYPE_HISTORY).get("hashtags").toString());
        assertEquals("[\"scala\"]",
                awaitType(secondSocket, PostJson.TYPE_HISTORY).get("hashtags").toString());
    }

    /** A new search clears the previous one's rows rather than appending. */
    @Test
    public void replacesTheListWhenTheHashtagChanges() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService().returning(posts("1"));

        ActorRef<UserActor.Command> user = spawnUser(socket, service);

        user.tell(new UserActor.FromClient("java"));
        assertFalse(awaitType(socket, PostJson.TYPE_POSTS).get("append").asBoolean());

        user.tell(new UserActor.FromClient("scala"));
        JsonNode second = awaitType(socket, PostJson.TYPE_POSTS);
        assertEquals("scala", second.get("hashtag").asText());
        assertFalse(second.get("append").asBoolean());
        // The same id as before, which proves the seen-ids set was cleared:
        // without that this post would have been filtered as a duplicate.
        assertEquals(Collections.singletonList("1"), idsOf(second));
    }

    /** Empty input is refused with a notice, and nothing is fetched. */
    @Test
    public void refusesEmptyInput() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService();

        ActorRef<UserActor.Command> user = spawnUser(socket, service);

        awaitType(socket, PostJson.TYPE_NOTICE);
        user.tell(new UserActor.FromClient("   "));

        assertTrue(awaitType(socket, PostJson.TYPE_NOTICE)
                .get("message").asText().contains("enter a hashtag"));
        assertEquals(0, service.calls.get());
    }

    /** Null text from the client is survived rather than thrown on. */
    @Test
    public void survivesNullTextFromTheClient() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService();

        ActorRef<UserActor.Command> user = spawnUser(socket, service);

        awaitType(socket, PostJson.TYPE_NOTICE);
        user.tell(new UserActor.FromClient(null));

        assertTrue(awaitType(socket, PostJson.TYPE_NOTICE)
                .get("message").asText().contains("enter a hashtag"));
    }

    /** Boundary: a hashtag with a space in it is rejected, as on the HTTP side. */
    @Test
    public void rejectsAMalformedHashtag()
    {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService();

        ActorRef<UserActor.Command> user = spawnUser(socket, service);

        awaitType(socket, PostJson.TYPE_NOTICE);
        user.tell(new UserActor.FromClient("java scala"));

        assertTrue(awaitType(socket, PostJson.TYPE_NOTICE)
                .get("message").asText().contains("valid hashtag"));
        assertEquals(0, service.calls.get());
    }

    /**
     * A leading {@code #} is stripped rather than rejected.
     *
     * <p>Typing it is an understandable mistake rather than a malformed
     * request, so unlike the HTTP controller this accepts it.</p>
     */
    @Test
    public void stripsALeadingHashAndLowerCases() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService().returning(posts("1"));

        ActorRef<UserActor.Command> user = spawnUser(socket, service);
        user.tell(new UserActor.FromClient("  #Java  "));

        assertEquals("java", awaitType(socket, PostJson.TYPE_POSTS).get("hashtag").asText());
        assertEquals("java", service.lastHashtag);
    }

    /**
     * A failed fetch tells the user and keeps the actor alive.
     *
     * <p>Mastodon being briefly unreachable is an expected condition rather
     * than a bug, so it is reported and retried on the next tick. It is
     * deliberately <em>not</em> a thrown exception: that would restart the
     * actor and lose this connection's history, which is what the supervisor in
     * step 5 is reserved for.</p>
     */
    @Test
    public void reportsAFailedFetchAndCarriesOn() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService()
                .failing(new RuntimeException("mastodon is down"))
                .returning(posts("1"));

        ActorRef<UserActor.Command> user = spawnUser(socket, service);
        awaitType(socket, PostJson.TYPE_NOTICE);
        user.tell(new UserActor.FromClient("java"));

        assertTrue(awaitType(socket, PostJson.TYPE_NOTICE)
                .get("message").asText().contains("Could not reach Mastodon"));

        // Still running: the next tick fetches again and pushes what it finds.
        assertEquals(Collections.singletonList("1"), idsOf(awaitType(socket, PostJson.TYPE_POSTS)));
    }

    /** Before any search the timer fires but no request is made. */
    @Test
    public void doesNotFetchBeforeAHashtagIsChosen() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService();

        spawnUser(socket, service);

        awaitType(socket, PostJson.TYPE_NOTICE);
        socket.expectNoMessage(Duration.ofMillis(300));
        assertEquals(0, service.calls.get());
    }

    /**
     * The actor stops when told, taking its timer with it.
     *
     * <p>This is what prevents a leak: {@code StreamController} sends
     * {@link UserActor.Stop} when the socket closes, and a stopped actor's
     * timers are cancelled by Pekko automatically. Without it, every closed
     * browser tab would leave an actor polling Mastodon for a page nobody is
     * looking at.</p>
     */
    @Test
    public void stopsWhenToldTo() {
        TestProbe<String> socket = testKit.createTestProbe();
        ActorRef<UserActor.Command> user = spawnUser(socket, new FakeService());

        awaitType(socket, PostJson.TYPE_NOTICE);
        user.tell(UserActor.Stop.INSTANCE);

        TestProbe<Void> watcher = testKit.createTestProbe();
        watcher.expectTerminated(user);
    }

    /**
     * The three-argument factory exists and uses the production interval.
     *
     * <p>{@code StreamController} calls that overload, so it needs a test of
     * its own: every other test here uses the one that takes an interval.</p>
     */
    @Test
    public void productionFactoryUsesTheProductionInterval() {
        TestProbe<String> socket = testKit.createTestProbe();

        testKit.spawn(UserActor.create(
                socket.getRef(), new FakeService(), new Tasks().supervisor));

        awaitType(socket, PostJson.TYPE_NOTICE);
        assertEquals(5L, UserActor.REFRESH_INTERVAL.toSeconds());
    }

    /**
     * Posts that arrive are sent to all three analysis actors.
     *
     * <p>The guidelines ask for a separate actor class per individual task;
     * this is the assertion that all three are actually used rather than merely
     * existing. Each probe stands in for one teammate's actor.</p>
     */
    @Test
    public void sendsFreshPostsToAllThreeAnalysisActors() {
        TestProbe<String> socket = testKit.createTestProbe();
        Tasks tasks = new Tasks();
        FakeService service = new FakeService().returning(posts("1", "2"));

        ActorRef<UserActor.Command> user = testKit.spawn(UserActor.create(
                socket.getRef(), service, tasks.supervisor, FAST_REFRESH));
        user.tell(new UserActor.FromClient("java"));

        ReadabilityActor.Analyze readability =
                (ReadabilityActor.Analyze) tasks.readability.receiveMessage();
        assertEquals("java", readability.hashtag);
        assertEquals(2, readability.posts.size());

        SentimentActor.Analyze sentiment =
                (SentimentActor.Analyze) tasks.sentiment.receiveMessage();
        assertEquals("java", sentiment.hashtag);

        StatisticsMessages.ComputeStatistics statistics =
                (StatisticsMessages.ComputeStatistics) tasks.statistics.receiveMessage();
        assertEquals("java", statistics.hashtag());
        assertEquals(2, statistics.posts().size());

        AuthorMessages.AnalyzeAuthors authors =
                (AuthorMessages.AnalyzeAuthors) tasks.authors.receiveMessage();
        assertEquals("java", authors.hashtag());
        assertEquals(2, authors.posts().size());
    }

    /**
     * The analyses cover everything on screen, not just the newest arrivals.
     *
     * <p>This is the distinction that matters for the statistics panel. After a
     * refresh brings one new post on top of two existing ones, the actors are
     * asked about <em>three</em> posts. Sending only the new one would give a
     * panel reading "1 post, 1 positive" after every tick: arithmetically
     * correct and useless.</p>
     */
    @Test
    public void analysesCoverEveryPostOnScreen() {
        TestProbe<String> socket = testKit.createTestProbe();
        Tasks tasks = new Tasks();
        FakeService service = new FakeService()
                .returning(posts("1", "2"))
                .returning(posts("3"));

        ActorRef<UserActor.Command> user = testKit.spawn(UserActor.create(
                socket.getRef(), service, tasks.supervisor, FAST_REFRESH));
        user.tell(new UserActor.FromClient("java"));

        assertEquals(2, ((ReadabilityActor.Analyze) tasks.readability.receiveMessage())
                .posts.size());
        assertEquals(3, ((ReadabilityActor.Analyze) tasks.readability.receiveMessage())
                .posts.size());
    }

    /** A refresh that finds nothing new triggers no analysis either. */
    @Test
    public void doesNotReanalyseWhenNothingIsNew() {
        TestProbe<String> socket = testKit.createTestProbe();
        Tasks tasks = new Tasks();
        FakeService service = new FakeService()
                .returning(posts("1"))
                .returning(Collections.emptyList());

        ActorRef<UserActor.Command> user = testKit.spawn(UserActor.create(
                socket.getRef(), service, tasks.supervisor, FAST_REFRESH));
        user.tell(new UserActor.FromClient("java"));

        tasks.readability.receiveMessage();
        tasks.readability.expectNoMessage(Duration.ofMillis(300));
    }

    /**
     * A readability result is pushed to the browser.
     *
     * <p>My individual part, now arriving over the socket. The result is
     * delivered through the message adapter, which is the only way a reply of
     * a foreign type can reach this actor.</p>
     */
    @Test
    public void pushesAReadabilityResultToTheBrowser() {
        TestProbe<String> socket = testKit.createTestProbe();
        Tasks tasks = new Tasks();
        FakeService service = new FakeService().returning(posts("1"));

        ActorRef<UserActor.Command> user = testKit.spawn(UserActor.create(
                socket.getRef(), service, tasks.supervisor, FAST_REFRESH));
        user.tell(new UserActor.FromClient("java"));

        ReadabilityActor.Analyze request =
                (ReadabilityActor.Analyze) tasks.readability.receiveMessage();
        request.replyTo.tell(new ReadabilityActor.Result("java",
                new ReadabilityScore(3, 1, 4, 80.0, 2.0),
                Collections.singletonMap("1", new ReadabilityScore(3, 1, 4, 80.0, 2.0))));

        JsonNode pushed = awaitType(socket, PostJson.TYPE_READABILITY);
        assertEquals("java", pushed.get("hashtag").asText());
        assertEquals(3, pushed.get("overview").get("words").asInt());
    }

    /** A sentiment result is pushed to the browser. */
    @Test
    public void pushesASentimentResultToTheBrowser() {
        TestProbe<String> socket = testKit.createTestProbe();
        Tasks tasks = new Tasks();
        FakeService service = new FakeService().returning(posts("1"));

        ActorRef<UserActor.Command> user = testKit.spawn(UserActor.create(
                socket.getRef(), service, tasks.supervisor, FAST_REFRESH));
        user.tell(new UserActor.FromClient("java"));

        SentimentActor.Analyze request =
                (SentimentActor.Analyze) tasks.sentiment.receiveMessage();
        request.replyTo.tell(new SentimentActor.Result("java", Sentiment.HAPPY,
                Collections.singletonMap("1", Sentiment.HAPPY)));

        assertEquals("happy", awaitType(socket, PostJson.TYPE_SENTIMENT)
                .get("overall").asText());
    }

    /** A statistics result is pushed to the browser, in Om's envelope. */
    @Test
    public void pushesAStatisticsResultToTheBrowser() {
        TestProbe<String> socket = testKit.createTestProbe();
        Tasks tasks = new Tasks();
        FakeService service = new FakeService().returning(posts("1"));

        ActorRef<UserActor.Command> user = testKit.spawn(UserActor.create(
                socket.getRef(), service, tasks.supervisor, FAST_REFRESH));
        user.tell(new UserActor.FromClient("java"));

        StatisticsMessages.ComputeStatistics request =
                (StatisticsMessages.ComputeStatistics) tasks.statistics.receiveMessage();
        request.replyTo().tell(new StatisticsMessages.StatisticsResult("java",
                new PostStatistics(1, 1, 0, 0, 0)));

        assertEquals(1, awaitType(socket, StatisticsJson.TYPE).get("total").asInt());
    }

    /**
     * A result for a hashtag the user has moved away from is dropped.
     *
     * <p>Otherwise a slow analysis of the previous search would repaint the
     * panels under the current one &mdash; numbers describing posts that are no
     * longer on screen.</p>
     */
    @Test
    public void dropsAnAnalysisResultForAnAbandonedHashtag() {
        TestProbe<String> socket = testKit.createTestProbe();
        Tasks tasks = new Tasks();
        FakeService service = new FakeService().returning(posts("1"));

        ActorRef<UserActor.Command> user = testKit.spawn(UserActor.create(
                socket.getRef(), service, tasks.supervisor, FAST_REFRESH));
        user.tell(new UserActor.FromClient("java"));

        ReadabilityActor.Analyze stale =
                (ReadabilityActor.Analyze) tasks.readability.receiveMessage();

        user.tell(new UserActor.FromClient("scala"));

        // Wait until the switch has actually been processed. The results below
        // travel through the message adapter, a different sender from this
        // test thread, so without this the stale reply could be handled before
        // the switch and the test would be asserting on thread scheduling.
        JsonNode history;
        do {
            history = awaitType(socket, PostJson.TYPE_HISTORY);
        } while (!"scala".equals(history.get("hashtags").get(0).asText()));

        // The stale reply first, then a current one. Only two readability
        // results are ever produced in this test, so if the first push to
        // arrive names "scala" the stale one was dropped rather than merely
        // overtaken.
        stale.replyTo.tell(new ReadabilityActor.Result("java",
                ReadabilityScore.EMPTY, Collections.emptyMap()));
        stale.replyTo.tell(new ReadabilityActor.Result("scala",
                ReadabilityScore.EMPTY, Collections.emptyMap()));

        assertEquals("scala", awaitType(socket, PostJson.TYPE_READABILITY)
                .get("hashtag").asText());
    }

    /**
     * Posts are shown before the supervisor has replied; the analyses wait.
     *
     * <p>The supervisor's reply and the first fetch race each other, and on a
     * fast fetch the posts win. This pins the behaviour for that case: the rows
     * appear immediately, no analysis is dispatched because there is nowhere to
     * send it, and when the reply does land the actor analyses what is already
     * on screen rather than waiting for the next post &mdash; which on a quiet
     * hashtag could be minutes.</p>
     *
     * <p>A plain {@link TestProbe} is the supervisor here precisely because it
     * records without replying, which is what lets the test hold the reply back
     * until it chooses.</p>
     */
    @Test
    public void showsPostsBeforeTheSupervisorRepliesAndAnalysesWhenItDoes() {
        TestProbe<String> socket = testKit.createTestProbe();
        TestProbe<SupervisorActor.Command> supervisor = testKit.createTestProbe();
        TestProbe<ReadabilityActor.Command> readability = testKit.createTestProbe();
        TestProbe<SentimentActor.Command> sentiment = testKit.createTestProbe();
        TestProbe<StatisticsMessages.Command> statistics = testKit.createTestProbe();
        TestProbe<AuthorMessages.Command> authors = testKit.createTestProbe();
        FakeService service = new FakeService().returning(posts("1", "2"));

        ActorRef<UserActor.Command> user = testKit.spawn(UserActor.create(
                socket.getRef(), service, supervisor.getRef(), FAST_REFRESH));

        SupervisorActor.GetTaskActors request =
                (SupervisorActor.GetTaskActors) supervisor.receiveMessage();

        user.tell(new UserActor.FromClient("java"));

        // Posts arrive with no task actors available, so nothing is analysed.
        assertEquals(2, idsOf(awaitType(socket, PostJson.TYPE_POSTS)).size());
        readability.expectNoMessage(Duration.ofMillis(200));

        request.replyTo.tell(new SupervisorActor.TaskActors(
                readability.getRef(), sentiment.getRef(), statistics.getRef(),
                authors.getRef()));

        // The reply triggers an analysis of what is already displayed.
        assertEquals(2, ((ReadabilityActor.Analyze) readability.receiveMessage())
                .posts.size());
        assertNotNull(sentiment.receiveMessage());
        assertNotNull(statistics.receiveMessage());
        assertNotNull(authors.receiveMessage());
    }

    /**
     * A fetch result for a hashtag the user has left is ignored.
     *
     * <p>{@code PostsFetched} is package-private, so this test can send one
     * directly rather than contriving a slow HTTP response. That is the
     * advantage of keeping the message package-private instead of public: it
     * is unreachable from the application and reachable from its test.</p>
     */
    @Test
    public void ignoresAFetchResultForAnAbandonedHashtag() {
        TestProbe<String> socket = testKit.createTestProbe();
        FakeService service = new FakeService().returning(posts("1"));

        ActorRef<UserActor.Command> user = spawnUser(socket, service);
        user.tell(new UserActor.FromClient("java"));
        awaitType(socket, PostJson.TYPE_POSTS);

        user.tell(new UserActor.PostsFetched("python", posts("99"), true, null));

        // Nothing for #python is ever pushed: the service keeps returning the
        // same post, which de-duplication swallows, so the socket stays quiet.
        socket.expectNoMessage(Duration.ofMillis(300));
    }

    /**
     * A null entry in a fetched page is skipped rather than thrown on.
     *
     * <p>A thrown exception here would kill the connection and lose the user's
     * history, which is a disproportionate response to one malformed item.</p>
     */
    @Test
    public void skipsNullPostsFromTheService() {
        TestProbe<String> socket = testKit.createTestProbe();
        List<Post> withNull = new ArrayList<>(posts("1"));
        withNull.add(null);
        FakeService service = new FakeService().returning(withNull);

        ActorRef<UserActor.Command> user = spawnUser(socket, service);
        user.tell(new UserActor.FromClient("java"));

        assertEquals(Collections.singletonList("1"),
                idsOf(awaitType(socket, PostJson.TYPE_POSTS)));
    }

    /** A sentiment result for an abandoned hashtag is dropped. */
    @Test
    public void dropsASentimentResultForAnAbandonedHashtag() {
        TestProbe<String> socket = testKit.createTestProbe();
        Tasks tasks = new Tasks();
        FakeService service = new FakeService().returning(posts("1"));

        ActorRef<UserActor.Command> user = testKit.spawn(UserActor.create(
                socket.getRef(), service, tasks.supervisor, FAST_REFRESH));
        user.tell(new UserActor.FromClient("java"));

        SentimentActor.Analyze request =
                (SentimentActor.Analyze) tasks.sentiment.receiveMessage();

        // #python was never searched, so this result is for nothing on screen.
        request.replyTo.tell(new SentimentActor.Result("python", Sentiment.SAD,
                Collections.emptyMap()));
        request.replyTo.tell(new SentimentActor.Result("java", Sentiment.HAPPY,
                Collections.emptyMap()));

        assertEquals("happy", awaitType(socket, PostJson.TYPE_SENTIMENT)
                .get("overall").asText());
    }

    /** A statistics result for an abandoned hashtag is dropped. */
    @Test
    public void dropsAStatisticsResultForAnAbandonedHashtag() {
        TestProbe<String> socket = testKit.createTestProbe();
        Tasks tasks = new Tasks();
        FakeService service = new FakeService().returning(posts("1"));

        ActorRef<UserActor.Command> user = testKit.spawn(UserActor.create(
                socket.getRef(), service, tasks.supervisor, FAST_REFRESH));
        user.tell(new UserActor.FromClient("java"));

        StatisticsMessages.ComputeStatistics request =
                (StatisticsMessages.ComputeStatistics) tasks.statistics.receiveMessage();

        request.replyTo().tell(new StatisticsMessages.StatisticsResult("python",
                new PostStatistics(99, 0, 0, 99, 0)));
        request.replyTo().tell(new StatisticsMessages.StatisticsResult("java",
                new PostStatistics(1, 1, 0, 0, 0)));

        assertEquals(1, awaitType(socket, StatisticsJson.TYPE).get("total").asInt());
    }

    /**
     * An author analysis result is pushed to the browser as an "authors" message.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void pushesAnAuthorsResultToTheBrowser() {
        TestProbe<String> socket = testKit.createTestProbe();
        Tasks tasks = new Tasks();
        FakeService service = new FakeService().returning(posts("1"));

        ActorRef<UserActor.Command> user = testKit.spawn(UserActor.create(
                socket.getRef(), service, tasks.supervisor, FAST_REFRESH));
        user.tell(new UserActor.FromClient("java"));

        AuthorMessages.AnalyzeAuthors request =
                (AuthorMessages.AnalyzeAuthors) tasks.authors.receiveMessage();
        request.replyTo().tell(new AuthorMessages.AuthorsResult("java",
                List.of(new AuthorStat("someone", "Someone", 1))));

        JsonNode pushed = awaitType(socket, AuthorJson.TYPE);
        assertEquals("java", pushed.get("hashtag").asText());
        assertEquals(1, pushed.get("authors").size());
        assertEquals("someone", pushed.get("authors").get(0).get("acct").asText());
        assertEquals(1, pushed.get("authors").get(0).get("postCount").asInt());
    }

    /**
     * An author analysis result for an abandoned hashtag is dropped; only the
     * current hashtag's result reaches the browser.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void dropsAnAuthorsResultForAnAbandonedHashtag() {
        TestProbe<String> socket = testKit.createTestProbe();
        Tasks tasks = new Tasks();
        FakeService service = new FakeService().returning(posts("1"));

        ActorRef<UserActor.Command> user = testKit.spawn(UserActor.create(
                socket.getRef(), service, tasks.supervisor, FAST_REFRESH));
        user.tell(new UserActor.FromClient("java"));

        AuthorMessages.AnalyzeAuthors request =
                (AuthorMessages.AnalyzeAuthors) tasks.authors.receiveMessage();

        request.replyTo().tell(new AuthorMessages.AuthorsResult("python",
                List.of(new AuthorStat("other", "Other", 99))));
        request.replyTo().tell(new AuthorMessages.AuthorsResult("java",
                List.of(new AuthorStat("someone", "Someone", 1))));

        JsonNode pushed = awaitType(socket, AuthorJson.TYPE);
        assertEquals("java", pushed.get("hashtag").asText());
        assertEquals("someone", pushed.get("authors").get(0).get("acct").asText());
    }

    /**
     * Word statistics are dispatched to their actor, and only results for the
     * currently selected hashtag are pushed to the browser.
     * @author Ajita Jane Antony Vincent
     */
    @Test
    public void pushesWordStatsResultAndDropsStaleWordStats() {
        TestProbe<String> socket = testKit.createTestProbe();

        TestProbe<ReadabilityActor.Command> readability = testKit.createTestProbe();
        TestProbe<SentimentActor.Command> sentiment = testKit.createTestProbe();
        TestProbe<StatisticsMessages.Command> statistics = testKit.createTestProbe();
        TestProbe<AuthorMessages.Command> authors = testKit.createTestProbe();
        TestProbe<WordStatsMessages.Command> wordStats = testKit.createTestProbe();

        ActorRef<SupervisorActor.Command> supervisor = testKit.spawn(
                StubSupervisor.create(new SupervisorActor.TaskActors(
                        readability.getRef(),
                        sentiment.getRef(),
                        statistics.getRef(),
                        authors.getRef(),
                        wordStats.getRef()
                ))
        );

        FakeService service = new FakeService().returning(posts("1"));

        ActorRef<UserActor.Command> user = testKit.spawn(UserActor.create(
                socket.getRef(), service, supervisor, FAST_REFRESH));

        user.tell(new UserActor.FromClient("java"));

        // Verify that UserActor dispatched the word-statistics task.
        WordStatsMessages.ComputeWordStats request =
                (WordStatsMessages.ComputeWordStats) wordStats.receiveMessage();

        assertEquals("java", request.hashtag());
        assertEquals(1, request.posts().size());

        // A result for an old hashtag must be ignored.
        request.replyTo().tell(new WordStatsMessages.WordStatsResult(
                "python", Map.of("python", 5L)));

        // A result for the current hashtag must reach the browser.
        request.replyTo().tell(new WordStatsMessages.WordStatsResult(
                "java", Map.of("java", 3L, "programming", 2L)));

        JsonNode pushed = awaitType(socket, "wordStats");

        assertEquals("java", pushed.get("hashtag").asText());
        assertEquals(3L, pushed.get("frequencies").get("java").asLong());
        assertEquals(2L, pushed.get("frequencies").get("programming").asLong());
    }


    /** The initial push size is the ten the deliverable names. */
    @Test
    public void initialPostCountIsTen() {
        assertEquals(10, UserActor.INITIAL_POST_COUNT);
    }
}

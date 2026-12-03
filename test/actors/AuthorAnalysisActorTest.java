package actors;

import actors.AuthorMessages.AnalyzeAuthors;
import actors.AuthorMessages.AuthorsResult;
import actors.AuthorMessages.Command;
import models.AuthorStat;
import models.Post;
import org.apache.pekko.actor.testkit.typed.javadsl.ActorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.SupervisorStrategy;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import services.analysis.AuthorAnalyzer;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertThrows;

/**
 * Pekko TestKit tests for {@link AuthorAnalysisActor}.
 *
 * <p>The actor is given the real Delivery 1 {@link AuthorAnalyzer}, so every
 * reply is checked against the exact expected ranking. No Mastodon call is
 * involved. Equivalence classes: {@code null} analyser, no posts, {@code null}
 * post list, a single author, different counts with ties, more authors than
 * the limit, {@code null} posts and posts without an account, several requests
 * in a row, several senders, and a failure during processing (restart).</p>
 *
 * @author Jeyasurya Chandrasekaran
 */
public class AuthorAnalysisActorTest {

    /** One actor system for the whole class. */
    private static ActorTestKit testKit;

    /**
     * Starts the shared actor system.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @BeforeClass
    public static void startActorSystem() {
        testKit = ActorTestKit.create();
    }

    /**
     * Shuts the actor system down so the build terminates cleanly.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @AfterClass
    public static void stopActorSystem() {
        testKit.shutdownTestKit();
    }

    /**
     * Builds a test post by the given author; the display name equals the account.
     *
     * @param acct author account
     * @return a post by that author
     * @author Jeyasurya Chandrasekaran
     */
    private static Post post(String acct) {
        return new Post("1", acct, acct, Instant.parse("2026-11-05T10:00:00Z"), "en",
                "text", "https://mastodon.social/@x/1", "public");
    }

    /**
     * Spawns a fresh actor backed by the real analyser.
     *
     * @return the actor
     * @author Jeyasurya Chandrasekaran
     */
    private static ActorRef<Command> spawnActor() {
        return testKit.spawn(AuthorAnalysisActor.create(new AuthorAnalyzer()));
    }

    /**
     * An analyser that fails on its first call and works normally after that,
     * used to check that the actor is restarted.
     *
     * @author Jeyasurya Chandrasekaran
     */
    private static final class FailOnceAnalyzer extends AuthorAnalyzer {

        /** Whether the first, failing call has already happened. */
        private final AtomicBoolean failed = new AtomicBoolean(false);

        /**
         * Throws on the first call, then delegates to the real analysis.
         *
         * @param posts the posts to rank
         * @return the top authors, from the second call on
         * @author Jeyasurya Chandrasekaran
         */
        @Override
        public List<AuthorStat> topAuthors(List<Post> posts) {
            if (failed.compareAndSet(false, true)) {
                throw new IllegalStateException("simulated failure");
            }
            return super.topAuthors(posts);
        }
    }

    /**
     * A {@code null} analyser is rejected when the behaviour is created.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void createRejectsNullAnalyzer() {
        assertThrows(NullPointerException.class, () -> AuthorAnalysisActor.create(null));
    }

    /**
     * With no posts, the actor replies with an empty ranking and the request's hashtag.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void repliesWithNoAuthorsForNoPosts() {
        ActorRef<Command> actor = spawnActor();
        TestProbe<AuthorsResult> probe = testKit.createTestProbe(AuthorsResult.class);

        actor.tell(new AnalyzeAuthors("java", List.of(), probe.getRef()));

        probe.expectMessage(new AuthorsResult("java", List.of()));
    }

    /**
     * A {@code null} post list is treated as empty.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void repliesWithNoAuthorsForNullPosts() {
        ActorRef<Command> actor = spawnActor();
        TestProbe<AuthorsResult> probe = testKit.createTestProbe(AuthorsResult.class);

        actor.tell(new AnalyzeAuthors("java", null, probe.getRef()));

        probe.expectMessage(new AuthorsResult("java", List.of()));
    }

    /**
     * One author with one post gives a ranking of exactly that author.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void repliesWithSingleAuthor() {
        ActorRef<Command> actor = spawnActor();
        TestProbe<AuthorsResult> probe = testKit.createTestProbe(AuthorsResult.class);

        actor.tell(new AnalyzeAuthors("java", List.of(post("alice")), probe.getRef()));

        probe.expectMessage(new AuthorsResult("java",
                List.of(new AuthorStat("alice", "alice", 1))));
    }

    /**
     * Authors are ranked by post count, highest first, and equal counts are
     * ordered alphabetically by account.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void ranksByCountThenAccount() {
        ActorRef<Command> actor = spawnActor();
        TestProbe<AuthorsResult> probe = testKit.createTestProbe(AuthorsResult.class);

        actor.tell(new AnalyzeAuthors("java", List.of(
                post("carol"), post("bob"), post("alice"), post("bob"),
                post("dave"), post("alice"), post("bob")), probe.getRef()));

        probe.expectMessage(new AuthorsResult("java", List.of(
                new AuthorStat("bob", "bob", 3),
                new AuthorStat("alice", "alice", 2),
                new AuthorStat("carol", "carol", 1),
                new AuthorStat("dave", "dave", 1))));
    }

    /**
     * Boundary: with eleven authors only the top ten are returned.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void keepsOnlyTheTopTenAuthors() {
        ActorRef<Command> actor = spawnActor();
        TestProbe<AuthorsResult> probe = testKit.createTestProbe(AuthorsResult.class);

        List<Post> posts = new ArrayList<>();
        List<AuthorStat> expected = new ArrayList<>();
        for (int i = 0; i <= 10; i++) {
            String acct = String.format("user%02d", i);
            posts.add(post(acct));
            if (i < AuthorAnalyzer.DEFAULT_LIMIT) {
                expected.add(new AuthorStat(acct, acct, 1));
            }
        }

        actor.tell(new AnalyzeAuthors("java", posts, probe.getRef()));

        probe.expectMessage(new AuthorsResult("java", expected));
    }

    /**
     * {@code null} posts and posts without an account are skipped.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void skipsNullPostsAndPostsWithoutAccount() {
        ActorRef<Command> actor = spawnActor();
        TestProbe<AuthorsResult> probe = testKit.createTestProbe(AuthorsResult.class);

        actor.tell(new AnalyzeAuthors("java",
                Arrays.asList(null, post(""), post("alice"), null), probe.getRef()));

        probe.expectMessage(new AuthorsResult("java",
                List.of(new AuthorStat("alice", "alice", 1))));
    }

    /**
     * When new posts arrive, the sender asks again with the longer list, and
     * each request gets its own up-to-date answer, in order.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void answersEveryRequestInOrder() {
        ActorRef<Command> actor = spawnActor();
        TestProbe<AuthorsResult> probe = testKit.createTestProbe(AuthorsResult.class);

        actor.tell(new AnalyzeAuthors("java", List.of(post("bob")), probe.getRef()));
        actor.tell(new AnalyzeAuthors("java",
                List.of(post("bob"), post("alice"), post("alice")), probe.getRef()));

        probe.expectMessage(new AuthorsResult("java",
                List.of(new AuthorStat("bob", "bob", 1))));
        probe.expectMessage(new AuthorsResult("java", List.of(
                new AuthorStat("alice", "alice", 2),
                new AuthorStat("bob", "bob", 1))));
    }

    /**
     * Each reply goes only to the sender named in its own request, carrying
     * that request's hashtag.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void repliesToTheRightSender() {
        ActorRef<Command> actor = spawnActor();
        TestProbe<AuthorsResult> first = testKit.createTestProbe(AuthorsResult.class);
        TestProbe<AuthorsResult> second = testKit.createTestProbe(AuthorsResult.class);

        actor.tell(new AnalyzeAuthors("java", List.of(post("alice")), first.getRef()));
        actor.tell(new AnalyzeAuthors("scala", List.of(post("bob")), second.getRef()));

        first.expectMessage(new AuthorsResult("java",
                List.of(new AuthorStat("alice", "alice", 1))));
        second.expectMessage(new AuthorsResult("scala",
                List.of(new AuthorStat("bob", "bob", 1))));
        first.expectNoMessage();
    }

    /**
     * If processing a message throws, a restart strategy rebuilds the actor:
     * the failed request gets no reply and the next one is answered normally.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void restartsAfterFailureAndKeepsWorking() {
        ActorRef<Command> actor = testKit.spawn(
                Behaviors.supervise(AuthorAnalysisActor.create(new FailOnceAnalyzer()))
                        .onFailure(SupervisorStrategy.restart()));
        TestProbe<AuthorsResult> probe = testKit.createTestProbe(AuthorsResult.class);

        actor.tell(new AnalyzeAuthors("java", List.of(post("alice")), probe.getRef()));
        probe.expectNoMessage();

        actor.tell(new AnalyzeAuthors("java", List.of(post("alice")), probe.getRef()));
        probe.expectMessage(new AuthorsResult("java",
                List.of(new AuthorStat("alice", "alice", 1))));
    }
}

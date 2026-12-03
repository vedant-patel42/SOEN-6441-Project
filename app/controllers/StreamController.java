package controllers;

import actors.SupervisorActor;
import actors.UserActor;
import org.apache.pekko.NotUsed;
import org.apache.pekko.actor.ActorSystem;
import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.javadsl.Adapter;
import org.apache.pekko.japi.Pair;
import org.apache.pekko.stream.Materializer;
import org.apache.pekko.stream.OverflowStrategy;
import org.apache.pekko.stream.javadsl.Flow;
import org.apache.pekko.stream.javadsl.Sink;
import org.apache.pekko.stream.javadsl.Source;
import org.apache.pekko.stream.typed.javadsl.ActorSource;
import play.mvc.Controller;
import play.mvc.Result;
import play.mvc.WebSocket;
import services.MastodonService;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.util.Optional;
import java.util.UUID;

/**
 * The WebSocket side of the application: Delivery 2's server push.
 *
 * <p>This is a second controller alongside {@link MawaController}, and the
 * split is deliberate. {@code MawaController} answers HTTP requests and is
 * unchanged from Delivery 1. This class does one thing only: accept a WebSocket
 * and give it an actor. Keeping them apart means the request/response code
 * carries no dependency on the ActorSystem, and the forty-three controller
 * tests from Delivery 1 keep compiling untouched.</p>
 *
 * <p>Like {@code MawaController} it holds no application state. The per-user
 * state the guidelines ask for &mdash; the search history &mdash; lives in
 * {@link UserActor}, one instance per connection.</p>
 *
 * @author Vedant Patel
 */
@Singleton
public class StreamController extends Controller {

    /**
     * How many pushed messages may queue for a slow browser before the oldest
     * are dropped.
     *
     * <p>Large enough to absorb a burst of new posts, small enough that a
     * stalled tab cannot consume unbounded memory.</p>
     */
    private static final int SOCKET_BUFFER_SIZE = 100;

    /**
     * Play's ActorSystem.
     *
     * <p>Note the type: this is the <em>classic</em>
     * {@code org.apache.pekko.actor.ActorSystem}, because Play creates and owns
     * the system and its API predates Pekko Typed. Typed actors are started
     * under it through {@link Adapter#spawn}, which is the supported bridge
     * between the two APIs.</p>
     */
    private final ActorSystem actorSystem;

    /** Runs the Pekko Stream behind each WebSocket. */
    private final Materializer materializer;

    /**
     * Where posts come from.
     *
     * <p>Injected here and handed to each {@link UserActor}, because Guice
     * cannot inject into an actor &mdash; Pekko constructs actors, not Guice.
     * The controller is a Guice-managed object, so it is the natural place to
     * receive the service and pass it along as a constructor argument.</p>
     *
     * <p>Interface, not {@code MastodonServiceImpl}: that is what lets the
     * tests substitute a fake with no HTTP in it, which is the mocking section
     * 5 of the deliverable asks for.</p>
     */
    private final MastodonService service;

    /**
     * The single supervisor owning the three analysis actors.
     *
     * <p>Provided by {@code Module}, which is where it is spawned. Each user
     * actor is handed this reference and asks it for the task actors, so the
     * analysis actors are spawned once for the whole application rather than
     * once per connection &mdash; they are stateless, so sharing them is both
     * safe and the point.</p>
     */
    private final ActorRef<SupervisorActor.Command> supervisor;

    /**
     * Creates the controller with its collaborators injected.
     *
     * @param actorSystem  Play's ActorSystem, used to spawn the user actors
     * @param materializer materialises the stream behind each WebSocket
     * @param service      the Mastodon service each user actor fetches through
     * @param supervisor   the supervisor owning the analysis actors
     */
    @Inject
    public StreamController(ActorSystem actorSystem,
                            Materializer materializer,
                            MastodonService service,
                            ActorRef<SupervisorActor.Command> supervisor) {
        this.actorSystem = actorSystem;
        this.materializer = materializer;
        this.service = service;
        this.supervisor = supervisor;
    }

    /**
     * Serves the page that opens the WebSocket.
     *
     * <p>Returns a plain {@link Result} rather than a {@code CompletionStage}:
     * it renders a static template and performs no I/O. All the asynchrony is
     * behind {@link #stream()}.</p>
     *
     * @return the live page
     */
    public Result live() {
        return ok(views.html.live.render());
    }

    /**
     * The WebSocket endpoint: one {@link UserActor} per connection.
     *
     * <p>This is where Play's HTTP world meets Pekko's actor world, and it is
     * the only intricate method in the project. It has four parts.</p>
     *
     * <p><strong>1. A Source a typed actor can push into.</strong>
     * {@link ActorSource#actorRef} builds a stream Source whose
     * <em>materialised value</em> is an {@code ActorRef} of String: anything
     * told to that reference becomes an element flowing down the stream, and so
     * reaches the browser. The two lambdas are the completion and failure
     * matchers, deciding whether a given message should end the stream; neither
     * fires here, because this socket is closed by the browser going away
     * rather than by anything the server sends. The buffer size and
     * {@code dropHead} matter because a browser can read more slowly than the
     * server pushes &mdash; when the buffer fills, the oldest pending message
     * is discarded instead of the connection failing, which for a live feed is
     * the right trade.</p>
     *
     * <p><strong>2. Pre-materialising it.</strong> A stream's materialised
     * value normally comes into existence only when the stream is run, but the
     * actor needs that reference <em>before</em> the Flow can be assembled.
     * {@code preMaterialize} starts just this part of the stream early and
     * returns both halves as a {@link Pair}: the reference to push into, and a
     * fresh Source to hand to the Flow.</p>
     *
     * <p><strong>3. Spawning the user actor.</strong> {@link Adapter#spawn}
     * starts a typed actor under the classic system. The name has to be unique
     * across the whole system, hence the {@link UUID} &mdash; two browser tabs
     * are two connections, two actors and two independent search histories,
     * which is exactly what the guidelines require.</p>
     *
     * <p><strong>4. The inbound half, and shutdown.</strong> Text from the
     * browser is forwarded into the actor's mailbox.
     * {@code Sink.foreach} materialises a {@code CompletionStage} that
     * completes when the stream ends &mdash; which is precisely when the socket
     * closes &mdash; so a callback attached there is how the actor learns to
     * stop. Without it, every closed browser tab would leave an actor behind
     * with a live timer, pushing into a socket nobody is reading.</p>
     *
     * @return a WebSocket carrying text in both directions
     */
    public WebSocket stream() {
        return WebSocket.Text.accept(request -> {

            Source<String, ActorRef<String>> socketSource = ActorSource.actorRef(
                    text -> false,
                    text -> Optional.empty(),
                    SOCKET_BUFFER_SIZE,
                    OverflowStrategy.dropHead());

            Pair<ActorRef<String>, Source<String, NotUsed>> prematerialised =
                    socketSource.preMaterialize(materializer);

            ActorRef<String> socketOut = prematerialised.first();
            Source<String, NotUsed> outbound = prematerialised.second();

            ActorRef<UserActor.Command> user = Adapter.spawn(
                    actorSystem,
                    UserActor.create(socketOut, service, supervisor),
                    "user-" + UUID.randomUUID());

            Sink<String, ?> inbound = Sink.<String>foreach(
                            text -> user.tell(new UserActor.FromClient(text)))
                    .mapMaterializedValue(done -> {
                        done.whenComplete((ignored, failure) ->
                                user.tell(UserActor.Stop.INSTANCE));
                        return done;
                    });

            return Flow.fromSinkAndSource(inbound, outbound);
        });
    }
}

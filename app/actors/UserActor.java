package actors;

import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;
import org.apache.pekko.actor.typed.javadsl.TimerScheduler;

import java.time.Duration;

/**
 * One actor per WebSocket connection: the user's session.
 *
 * <p>Delivery 2's coding guidelines require "one actor instance for each user
 * (WebSocket connection)" and that the user's information, such as the search
 * history, is stored here. This class is that actor.</p>
 *
 * <p><strong>At this step it is deliberately incomplete.</strong> It owns the
 * three things that are hard to get right — the connection to the socket, a
 * repeating timer, and a clean shutdown — and nothing else. It knows nothing
 * about Mastodon, hashtags or analysis yet; those arrive in later steps, at
 * which point the tick stops announcing itself and starts fetching posts.</p>
 *
 * <p>Two properties of this actor are worth understanding because the rest of
 * the delivery rests on them:</p>
 *
 * <ul>
 *   <li><strong>It is per-connection, not shared.</strong> A new one is spawned
 *       for every WebSocket, so any field it holds is that user's alone. This
 *       is what will make a per-user search history safe without a single lock
 *       anywhere.</li>
 *   <li><strong>It processes one message at a time.</strong> The timer, the
 *       browser and (later) the analysis actors all send into the same mailbox,
 *       and the actor handles them sequentially, so its fields cannot be
 *       observed half-updated.</li>
 * </ul>
 *
 * @author Vedant Patel
 */
public class UserActor extends AbstractBehavior<UserActor.Command> {

    /**
     * Everything this actor accepts.
     *
     * <p>Note what this type buys: {@code socketOut} below is an
     * {@code ActorRef<String>}, so the compiler will not let this actor push
     * anything but text down the socket, and nothing can send this actor a
     * message outside the three below.</p>
     */
    public interface Command {
    }

    /** Text that arrived from the browser over the WebSocket. */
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

    /**
     * Sent by this actor's own timer.
     *
     * <p>A singleton, because the message carries no data: allocating a fresh
     * one every few seconds for the life of a connection would be waste.</p>
     */
    public static final class Tick implements Command {

        /** The only instance. */
        public static final Tick INSTANCE = new Tick();

        private Tick() {
        }
    }

    /**
     * The WebSocket closed, so this actor should stop.
     *
     * <p>Without this the actor would outlive its connection and keep its timer
     * running forever, pushing into a socket nobody is reading. Every closed
     * browser tab would leak one actor.</p>
     */
    public static final class Stop implements Command {

        /** The only instance. */
        public static final Stop INSTANCE = new Stop();

        private Stop() {
        }
    }

    /** How often the timer fires. Becomes the refresh interval in step 4. */
    public static final Duration TICK_INTERVAL = Duration.ofSeconds(3);

    /** Identifies the timer so it can be replaced or cancelled by key. */
    private static final String TICK_TIMER_KEY = "tick";

    /** The far end of the WebSocket. Anything told to this reaches the browser. */
    private final ActorRef<String> socketOut;

    /** How many ticks have been sent. Per-connection state, held safely. */
    private int tickCount;

    /**
     * Returns the behaviour to spawn for one WebSocket connection.
     *
     * <p>Two wrappers, in this order, and the order matters:
     * {@link Behaviors#setup} supplies the {@link ActorContext}, and
     * {@link Behaviors#withTimers} supplies a {@link TimerScheduler} whose
     * timers are tied to this actor's lifecycle — when the actor stops, its
     * timers are cancelled automatically, which is why {@link Stop} does not
     * have to cancel anything by hand.</p>
     *
     * @param socketOut where to send text so the browser receives it
     * @return a behaviour handling {@link Command}
     */
    public static Behavior<Command> create(ActorRef<String> socketOut) {
        return create(socketOut, TICK_INTERVAL);
    }

    /**
     * As {@link #create(ActorRef)}, but with the timer interval supplied.
     *
     * <p>This overload exists for the tests. A repeating timer can only be
     * observed by letting real time pass, so a test that used the production
     * interval would sit idle for three seconds per assertion. Tests pass a few
     * milliseconds instead and finish instantly.</p>
     *
     * <p>It is the same concession as {@code AuthorAnalyzer.topAuthors(posts,
     * limit)} in Delivery 1: the production call site uses the one-argument
     * form and the constant, and the extra parameter exists so the behaviour
     * can be tested rather than assumed.</p>
     *
     * @param socketOut    where to send text so the browser receives it
     * @param tickInterval how often the timer should fire
     * @return a behaviour handling {@link Command}
     */
    public static Behavior<Command> create(ActorRef<String> socketOut, Duration tickInterval) {
        return Behaviors.setup(context ->
                Behaviors.withTimers(timers ->
                        new UserActor(context, timers, socketOut, tickInterval)));
    }

    /**
     * Private: spawned through {@link #create}, never constructed directly.
     *
     * @param context      this actor's context
     * @param timers       scheduler tied to this actor's lifecycle
     * @param socketOut    the browser end of the WebSocket
     * @param tickInterval how often the timer should fire
     */
    private UserActor(ActorContext<Command> context,
                      TimerScheduler<Command> timers,
                      ActorRef<String> socketOut,
                      Duration tickInterval) {
        super(context);
        this.socketOut = socketOut;

        timers.startTimerAtFixedRate(TICK_TIMER_KEY, Tick.INSTANCE, tickInterval);

        // Sent from the constructor so the browser gets something immediately
        // rather than waiting out the first interval. In step 4 this becomes
        // the "10 latest results" the deliverable asks for on connection.
        socketOut.tell("connected");
        context.getLog().info("UserActor started for a new connection: {}", context.getSelf().path().name());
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
                .onMessage(Stop.class, this::onStop)
                .build();
    }

    /**
     * Echoes whatever the browser sent.
     *
     * <p>Placeholder behaviour. In step 4 this is where a new hashtag arrives
     * and is recorded in the search history.</p>
     *
     * @param message the text from the browser
     * @return {@code this}; the behaviour is unchanged
     */
    private Behavior<Command> onFromClient(FromClient message) {
        socketOut.tell("echo: " + message.text);
        return this;
    }

    /**
     * Pushes one line to the browser on each timer firing.
     *
     * <p>This is the whole point of the step: proof that the server can send
     * unprompted, with no request from the browser and no polling.</p>
     *
     * @param message the tick (carries nothing)
     * @return {@code this}; the behaviour is unchanged
     */
    private Behavior<Command> onTick(Tick message) {
        tickCount++;
        socketOut.tell("tick " + tickCount);
        return this;
    }

    /**
     * Stops this actor, and with it its timer.
     *
     * @param message the stop signal
     * @return {@link Behaviors#stopped()}
     */
    private Behavior<Command> onStop(Stop message) {
        getContext().getLog().info("UserActor stopping: {}", getContext().getSelf().path().name());
        return Behaviors.stopped();
    }
}
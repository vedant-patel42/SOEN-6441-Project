package controllers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.concurrent.CompletionException;
import org.junit.Test;
import services.MastodonAuthException;

/**
 * Unit tests for {@link MawaController#unwrap(Throwable)}.
 *
 * <p>Separated into its own class because the method is reached directly rather
 * than through an action. Both of its branches matter and only one of them is
 * reachable through the application: {@code MastodonService} builds its result
 * with {@code thenApply}, and a dependent completion stage always wraps a
 * failure in a {@link CompletionException} before {@code handle} observes it.
 * Calling the method directly is therefore the only way to cover the branch
 * that returns the throwable unchanged, which is why the method is
 * package-private rather than private.</p>
 *
 * <p>Partitions: a wrapped throwable, an unwrapped throwable, and a
 * {@code CompletionException} with no cause.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "JUnit tests
 * covering both branches of a CompletionException unwrapping helper". Reviewed
 * by the author.</p>
 *
 * @author Vedant Patel
 */
public class MawaControllerUnwrapTest {

    /**
     * Partition: a throwable wrapped in a {@link CompletionException}, which is
     * what every failed Mastodon call produces.
     */
    @Test
    public void returnsTheCauseOfACompletionException() {
        MastodonAuthException cause = new MastodonAuthException("Mastodon rejected the request");

        Throwable unwrapped = MawaController.unwrap(new CompletionException(cause));

        assertSame(cause, unwrapped);
        assertEquals("Mastodon rejected the request", unwrapped.getMessage());
    }

    /**
     * Partition: a throwable that is not wrapped.
     *
     * <p>Unreachable through the application today, but the branch keeps a
     * future caller from receiving the {@code null} that
     * {@code getCause()} would return.</p>
     */
    @Test
    public void returnsAnUnwrappedThrowableUnchanged() {
        IllegalStateException error = new IllegalStateException("not wrapped");

        assertSame(error, MawaController.unwrap(error));
    }

    /**
     * Partition: a {@link CompletionException} with no cause, which is legal to
     * construct. The method reports the absent cause rather than throwing.
     */
    @Test
    public void returnsNullForACompletionExceptionWithoutACause() {
        assertNull(MawaController.unwrap(new CompletionException(null)));
    }
}

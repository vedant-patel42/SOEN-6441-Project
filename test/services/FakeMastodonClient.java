package services;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import models.PageCursor;
import models.Post;

/**
 * Hand-written fake {@link MastodonClient} for unit tests.
 *
 * <p>Section 5.6 forbids calling the live Mastodon API from a unit test and
 * permits either "your own factory-generated mock class" or Mockito. This is
 * the former. It is used in preference to Mockito here for one reason: the
 * tests need to assert <em>how many times</em> the client was called, and a
 * counter that the test can read directly states that more plainly than a
 * verification call.</p>
 *
 * <p>It records every hashtag and cursor it was asked for, so a test can assert
 * both the number of calls and the arguments of each.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "hand-written
 * fake Mastodon client for unit tests that counts calls and records arguments".
 * Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
public class FakeMastodonClient implements MastodonClient {

    /** Posts handed back by every call. */
    private final List<Post> response;

    /** Every hashtag this fake has been asked for, in order. */
    private final List<String> requestedHashtags = new ArrayList<>();

    /** Every cursor this fake has been asked for, in order. */
    private final List<PageCursor> requestedCursors = new ArrayList<>();

    /** When set, every call completes exceptionally with this failure. */
    private RuntimeException failure;

    /**
     * Creates a fake that always returns the given posts.
     *
     * @param response posts to hand back from every call
     */
    public FakeMastodonClient(List<Post> response) {
        this.response = response;
    }

    /**
     * Makes every subsequent call fail, for testing that a failed request
     * caches nothing.
     *
     * @param failure the exception the returned stage completes with
     */
    public void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    /** {@inheritDoc} */
    @Override
    public CompletionStage<List<Post>> fetchHashtagTimeline(String hashtag,
                                                            PageCursor cursor) {
        requestedHashtags.add(hashtag);
        requestedCursors.add(cursor);

        if (failure != null) {
            CompletableFuture<List<Post>> failed = new CompletableFuture<>();
            failed.completeExceptionally(failure);
            return failed;
        }
        return CompletableFuture.completedFuture(response);
    }

    /** @return how many times this fake has been called */
    public int callCount() {
        return requestedHashtags.size();
    }

    /** @return the hashtags requested, in call order */
    public List<String> requestedHashtags() {
        return requestedHashtags;
    }

    /** @return the cursors requested, in call order */
    public List<PageCursor> requestedCursors() {
        return requestedCursors;
    }
}

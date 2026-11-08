package services;

import models.Post;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Hand-written fake {@link MastodonClient} for unit tests.
 *
 * @author Vedant Patel
 */
public class FakeMastodonClient implements MastodonClient {

    private final List<Post> response;

    private final List<String> requestedHashtags = new ArrayList<>();

    private final List<Optional<String>> requestedCursors = new ArrayList<>();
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
     * @param failure the exception the returned stage completes with
     */
    public void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletionStage<List<Post>> fetchHashtagTimeline(String hashtag) {
        return fetchHashtagTimeline(hashtag, Optional.empty());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletionStage<List<Post>> fetchHashtagTimeline(String hashtag,
                                                            Optional<String> maxId) {
        requestedHashtags.add(hashtag);
        requestedCursors.add(maxId);

        if (failure != null) {
            CompletableFuture<List<Post>> failed = new CompletableFuture<>();
            failed.completeExceptionally(failure);
            return failed;
        }
        return CompletableFuture.completedFuture(response);
    }

    /**
     * @return how many times this fake has been called
     */
    public int callCount() {
        return requestedHashtags.size();
    }

    /**
     * @return the hashtags requested, in call order
     */
    public List<String> requestedHashtags() {
        return requestedHashtags;
    }

    /**
     * @return the cursors requested, in call order
     */
    public List<Optional<String>> requestedCursors() {
        return requestedCursors;
    }
}

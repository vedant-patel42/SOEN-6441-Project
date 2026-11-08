package services;

/**
 * Base type for failures that happen while talking to the Mastodon API.
 *
 * <p>Catching this type catches every Mastodon-related failure; the subclasses
 * {@link MastodonAuthException} and {@link MastodonServiceException} let the
 * controller pick a message and HTTP status per kind of failure (section 5.2).</p>
 *
 * @author Vatsal Raviya
 */
public class MastodonException extends RuntimeException {

    /**
     * Creates the exception with a message.
     *
     * @param message a human-readable description of the failure
     * @author Vatsal Raviya
     */
    public MastodonException(String message) {
        super(message);
    }

    /**
     * Creates the exception with a message and an underlying cause.
     *
     * @param message a human-readable description of the failure
     * @param cause   the underlying error
     * @author Vatsal Raviya
     */
    public MastodonException(String message, Throwable cause) {
        super(message, cause);
    }
}

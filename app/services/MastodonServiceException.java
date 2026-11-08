package services;

/**
 * Thrown when Mastodon cannot be reached, times out, or returns an unexpected
 * error status (any non-2xx response other than 401/403).
 *
 * @author Vatsal Raviya
 */
public class MastodonServiceException extends MastodonException {

    /**
     * Creates the exception with a message.
     *
     * @param message a human-readable description of the failure
     * @author Vatsal Raviya
     */
    public MastodonServiceException(String message) {
        super(message);
    }

    /**
     * Creates the exception with a message and an underlying cause.
     *
     * @param message a human-readable description of the failure
     * @param cause   the underlying network or timeout error
     * @author Vatsal Raviya
     */
    public MastodonServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}

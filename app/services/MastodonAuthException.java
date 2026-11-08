package services;

/**
 * Thrown when Mastodon rejects the request because the access token is
 * missing, invalid or expired (HTTP 401 or 403).
 *
 * @author Vatsal Raviya
 */
public class MastodonAuthException extends MastodonException {

    /**
     * Creates the exception with a message.
     *
     * @param message a human-readable description of the failure
     * @author Vatsal Raviya
     */
    public MastodonAuthException(String message) {
        super(message);
    }
}

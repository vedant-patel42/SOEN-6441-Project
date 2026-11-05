package services;

public class MalformedPostException extends RuntimeException {
    public MalformedPostException(String message) {
        super(message);
    }
}

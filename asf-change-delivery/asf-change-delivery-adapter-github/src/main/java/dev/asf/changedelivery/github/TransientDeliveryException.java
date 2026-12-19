package dev.asf.changedelivery.github;

/** The platform did not answer, or answered that it is overloaded: repeating the delivery later may work. */
public class TransientDeliveryException extends RuntimeException {

    public TransientDeliveryException(String message) {
        super(message);
    }

    public TransientDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}

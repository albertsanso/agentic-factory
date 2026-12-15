package dev.asf.changedelivery.core;

/**
 * Delivery cannot succeed however often it is repeated: the App is not installed, the base commit is unknown to
 * the platform, the patch does not apply. The message is for people, so it never holds a credential. Any other
 * exception of a port means that repeating may help.
 */
public class DeliveryRefused extends RuntimeException {

    public DeliveryRefused(String message) {
        super(message);
    }

    public DeliveryRefused(String message, Throwable cause) {
        super(message, cause);
    }
}

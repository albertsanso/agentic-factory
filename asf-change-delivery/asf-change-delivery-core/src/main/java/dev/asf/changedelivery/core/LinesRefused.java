package dev.asf.changedelivery.core;

/** The platform refused a review with comments on lines, most likely because of one of them. */
public class LinesRefused extends DeliveryRefused {

    public LinesRefused(String message) {
        super(message);
    }
}

package de.ibikus.appa.hephaestus.modernjava.patterns.bridge;

/**
 * The abstraction side: what the workshop tells a customer. It holds a {@link Channel} instead of being one, so two
 * kinds of notices and two channels are four classes and not four combinations of classes ({@code OrderReadyBySms},
 * ...), and a third channel is one more class.
 */
// tag::notice[]
public interface Notice {

    Channel channel();

    String text();

    default void sendTo(String recipient) {
        String text = text();
        int limit = channel().maxLength();
        for (int from = 0; from < text.length(); ) {
            int to = from + Math.min(limit, text.length() - from);
            channel().deliver(recipient, text.substring(from, to));
            from = to;
        }
    }
}
// end::notice[]

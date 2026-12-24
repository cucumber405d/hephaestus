package de.ibikus.appa.hephaestus.modernjava.patterns.bridge;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class NoticeTest {

    private static final String READY = "Your order A-17 is ready. You can collect it at the workshop until 18:00.";
    private static final String REMINDER = "Order A-17 is still open: please pay 120.50 EUR.";

    private final List<String> sent = new ArrayList<>();

    @Test
    void everyNoticeGoesThroughEveryChannel() {
        new OrderReady("A-17", new EmailChannel(sent::add)).sendTo("anna");
        new PaymentReminder("A-17", Money.eur("120.50"), new EmailChannel(sent::add)).sendTo("anna");
        new OrderReady("A-17", new SmsChannel(sent::add)).sendTo("anna");
        new PaymentReminder("A-17", Money.eur("120.50"), new SmsChannel(sent::add)).sendTo("anna");

        assertThat(sent)
                .containsExactly(
                        "mail to anna: " + READY,
                        "mail to anna: " + REMINDER,
                        "sms to anna: " + READY.substring(0, 40),
                        "sms to anna: " + READY.substring(40),
                        "sms to anna: " + REMINDER.substring(0, 40),
                        "sms to anna: " + REMINDER.substring(40));
    }

    @Test
    void aNewChannelNeedsNoChangeInTheNotices() {
        var pager = new Channel() {
            @Override
            public int maxLength() {
                return 10;
            }

            @Override
            public void deliver(String recipient, String text) {
                sent.add(text);
            }
        };

        new PaymentReminder("A-17", Money.eur("120.50"), pager).sendTo("anna");

        assertThat(sent).hasSize(5).allSatisfy(part -> assertThat(part).hasSizeLessThanOrEqualTo(10));
        assertThat(String.join("", sent)).isEqualTo(REMINDER);
    }
}

package com.example.app.traffic.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.app.traffic.constant.RuleType;
import com.example.app.traffic.model.entity.TriggeredRuleViolation;
import com.example.app.traffic.model.response.TicketResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class LoggingNotificationServiceTest {

    private final LoggingNotificationService notificationService = new LoggingNotificationService();

    @Test
    void notifyTicketIssued_MasksPlateAndStripsCrlfControlCharacters() {
        Logger logger = (Logger) LoggerFactory.getLogger(LoggingNotificationService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        try {
            TicketResponse ticket =
                    new TicketResponse(
                            "tkt-101\r\nFORGED",
                            "metro-nyc\nINJECT",
                            "CAM-01",
                            "evt-99",
                            "NY-9842",
                            Instant.parse("2026-12-26T12:00:00Z"),
                            new BigDecimal("175.00"),
                            "USD",
                            List.of(
                                    new TriggeredRuleViolation(
                                            "SPEED-50",
                                            "Zone 50",
                                            RuleType.SPEED_LIMIT,
                                            new BigDecimal("175.00"),
                                            "ok")),
                            Instant.parse("2026-12-26T12:00:01Z"));

            notificationService.notifyTicketIssued(ticket);

            assertThat(appender.list).hasSize(1);
            String formatted = appender.list.getFirst().getFormattedMessage();
            assertThat(formatted)
                    .contains("tenantId='metro-nyc_INJECT'")
                    .contains("ticketId='tkt-101__FORGED'")
                    .contains("plate='*****42'")
                    .doesNotContain("NY-9842")
                    .doesNotContain("\r")
                    .doesNotContain("\n");
        } finally {
            logger.detachAppender(appender);
        }
    }

    @Test
    void maskLicensePlate_ShortBorderlineAndNullBounds_NeverLeakRawPlate() {
        assertThat(LoggingNotificationService.maskLicensePlate(null)).isEqualTo("**");
        assertThat(LoggingNotificationService.maskLicensePlate("")).isEqualTo("**");
        assertThat(LoggingNotificationService.maskLicensePlate("A")).isEqualTo("**");
        assertThat(LoggingNotificationService.maskLicensePlate("AB")).isEqualTo("**");
        assertThat(LoggingNotificationService.maskLicensePlate("ABC")).isEqualTo("*BC");
        assertThat(LoggingNotificationService.maskLicensePlate("CA-7788")).isEqualTo("*****88");

        assertThatThrownBy(() -> notificationService.notifyTicketIssued(null)).isInstanceOf(NullPointerException.class);
    }
}

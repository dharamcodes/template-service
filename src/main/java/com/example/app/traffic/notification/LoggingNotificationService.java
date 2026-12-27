package com.example.app.traffic.notification;

import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.traffic.model.response.TicketResponse;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** Default structured-logging notification adapter with CRLF sanitization and license-plate masking. */
@Slf4j
@Service
public class LoggingNotificationService implements NotificationService {

    @Override
    public void notifyTicketIssued(TicketResponse ticket) {
        Objects.requireNonNull(ticket, "ticket must not be null");
        log.info(
                "Ticket issued notification [no-op adapter]: tenantId='{}' ticketId='{}' deviceCode='{}'"
                        + " plate='{}' totalFine={} currency='{}' violations={}",
                IdentityContextUtils.sanitizeForLog(ticket.tenantId()),
                IdentityContextUtils.sanitizeForLog(ticket.ticketId()),
                IdentityContextUtils.sanitizeForLog(ticket.deviceCode()),
                maskLicensePlate(ticket.licensePlate()),
                ticket.totalFineAmount(),
                IdentityContextUtils.sanitizeForLog(ticket.currency()),
                ticket.violations().size());
    }

    static String maskLicensePlate(String rawPlate) {
        String sanitized = IdentityContextUtils.sanitizeForLog(rawPlate);
        if (sanitized == null || sanitized.length() <= 2) {
            return "**";
        }
        return "*".repeat(sanitized.length() - 2) + sanitized.substring(sanitized.length() - 2);
    }
}

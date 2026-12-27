package com.example.app.traffic.notification;

import com.example.app.traffic.model.response.TicketResponse;

/** Narrow outbound notification port isolating {@code TicketService} from external delivery providers. */
public interface NotificationService {

    void notifyTicketIssued(TicketResponse ticket);
}

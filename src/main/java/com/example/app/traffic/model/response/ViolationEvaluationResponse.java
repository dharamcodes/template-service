package com.example.app.traffic.model.response;

/** Evaluation outcome for a violation telemetry event (`ticket` is null when `ticketIssued` is false). */
public record ViolationEvaluationResponse(boolean ticketIssued, TicketResponse ticket) {}

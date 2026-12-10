package com.akoma.model;

import java.time.OffsetDateTime;

public record Booking(int id, int memberId, int sessionId, OffsetDateTime bookedAt,
                      BookingStatus status, OffsetDateTime cancelledAt) {
}

package com.akoma.model;

import java.time.LocalDate;
import java.util.Objects;

/**
 * A member. {@code id} is an {@code Integer} because it is null until the member has been
 * saved; {@code joinedOn} is always given by the caller, never taken from the clock.
 */
public record Member(Integer id, String fullName, String email, String phone,
                     LocalDate joinedOn, boolean active) {

    public Member {
        Objects.requireNonNull(fullName, "fullName");
        Objects.requireNonNull(email, "email");
        Objects.requireNonNull(joinedOn, "joinedOn");
        if (fullName.isBlank() || email.isBlank()) {
            throw new IllegalArgumentException("A member needs a name and an email");
        }
    }

    public static Member newMember(String fullName, String email, String phone,
                                   LocalDate joinedOn) {
        return new Member(null, fullName, email, phone, joinedOn, true);
    }

    public Member withPhone(String newPhone) {
        return new Member(id, fullName, email, newPhone, joinedOn, active);
    }

    /** Leaves out email and phone so contact details never reach logs or console output. */
    @Override
    public String toString() {
        return "Member[id=" + id + ", fullName=" + fullName + ", joinedOn=" + joinedOn
                + ", active=" + active + "]";
    }
}

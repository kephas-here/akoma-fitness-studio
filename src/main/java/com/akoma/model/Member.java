package com.akoma.model;

import java.time.LocalDate;

public record Member(Integer id, String fullName, String email, String phone, LocalDate joinedOn, boolean active) {

    public static Member newMember(String fullName, String email, String phone, LocalDate joinedOn) {
        return new Member(null, fullName, email, phone, joinedOn, true);
    }

    public Member withPhone(String newPhone) {
        return new Member(id, fullName, email, newPhone, joinedOn, active);
    }
}

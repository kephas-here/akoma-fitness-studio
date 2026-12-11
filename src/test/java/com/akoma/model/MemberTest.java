package com.akoma.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemberTest {

    private static final LocalDate JOINED_ON = LocalDate.of(2025, 2, 28);
    private static final String NAME_AND_EMAIL_REQUIRED = "A member needs a name and an email";

    @Test
    void newMemberHasNoIdAndIsActive() {
        Member member = Member.newMember("Adwoa Boakye", "adwoa.b@example.com", null, JOINED_ON);

        assertNull(member.id());
        assertTrue(member.active());
    }

    @Test
    void blankNameIsRejectedWithADomainMessage() {
        var thrown = assertThrows(IllegalArgumentException.class,
                () -> Member.newMember("  ", "adwoa.b@example.com", null, JOINED_ON));

        assertEquals(NAME_AND_EMAIL_REQUIRED, thrown.getMessage());
    }

    @Test
    void blankEmailIsRejectedWithADomainMessage() {
        var thrown = assertThrows(IllegalArgumentException.class,
                () -> Member.newMember("Adwoa Boakye", "", null, JOINED_ON));

        assertEquals(NAME_AND_EMAIL_REQUIRED, thrown.getMessage());
    }

    @Test
    void missingNameIsRejectedWithADomainMessage() {
        var thrown = assertThrows(IllegalArgumentException.class,
                () -> Member.newMember(null, "adwoa.b@example.com", null, JOINED_ON));

        assertEquals(NAME_AND_EMAIL_REQUIRED, thrown.getMessage());
    }

    @Test
    void missingJoinDateIsRejectedWithADomainMessage() {
        var thrown = assertThrows(IllegalArgumentException.class,
                () -> Member.newMember("Adwoa Boakye", "adwoa.b@example.com", null, null));

        assertEquals("A member needs a join date", thrown.getMessage());
    }

    @Test
    void toStringLeavesOutEmailAndPhone() {
        Member member = new Member(7, "Adwoa Boakye", "adwoa.b@example.com", "0244123456",
                JOINED_ON, true);

        String text = member.toString();

        assertTrue(text.contains("Adwoa Boakye"));
        assertFalse(text.contains("adwoa.b@example.com"));
        assertFalse(text.contains("0244123456"));
    }

    @Test
    void withPhoneChangesOnlyThePhone() {
        Member member = new Member(7, "Adwoa Boakye", "adwoa.b@example.com", "0244123456",
                JOINED_ON, true);

        Member changed = member.withPhone("0555000111");

        assertEquals(new Member(7, "Adwoa Boakye", "adwoa.b@example.com", "0555000111",
                JOINED_ON, true), changed);
    }
}

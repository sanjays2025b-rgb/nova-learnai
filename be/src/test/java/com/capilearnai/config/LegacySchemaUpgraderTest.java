package com.capilearnai.config;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class LegacySchemaUpgraderTest {

    @Test
    void usernameComesFromTheEmailBeforeTheAt() {
        assertThat(LegacySchemaUpgrader.usernameFromEmail("Meera.Iyer@school.test")).isEqualTo("meera.iyer");
        assertThat(LegacySchemaUpgrader.usernameFromEmail("arjun+bio@x.test")).isEqualTo("arjunbio");
    }

    @Test
    void shortOrOddEmailsStillGiveAValidUsername() {
        assertThat(LegacySchemaUpgrader.usernameFromEmail("ab@x.test")).isEqualTo("userab");
        assertThat(LegacySchemaUpgrader.usernameFromEmail("..x@x.test")).isEqualTo("userx");
        assertThat(LegacySchemaUpgrader.usernameFromEmail("a".repeat(40) + "@x.test")).hasSize(26);
        assertThat(LegacySchemaUpgrader.usernameFromEmail(null)).isEqualTo("user");
    }

    @Test
    void clashesGetANumber() {
        Set<String> taken = new HashSet<>(Set.of("meera"));
        assertThat(LegacySchemaUpgrader.uniqueUsername("meera", taken)).isEqualTo("meera2");
        assertThat(LegacySchemaUpgrader.uniqueUsername("meera", taken)).isEqualTo("meera3");
        assertThat(LegacySchemaUpgrader.uniqueUsername("arjun", taken)).isEqualTo("arjun");
    }

    @Test
    void derivedUsernamesMatchTheRegistrationRule() {
        for (String email : new String[] {"Meera.Iyer@school.test", "ab@x.test", "_x-y@z.test", "a".repeat(40) + "@x.test"}) {
            String u = LegacySchemaUpgrader.uniqueUsername(LegacySchemaUpgrader.usernameFromEmail(email), new HashSet<>());
            assertThat(u).matches(com.capilearnai.auth.dto.AuthDtos.USERNAME_PATTERN);
        }
    }
}

package com.halo.ecommerce.Entity;

import com.halo.ecommerce.Domain.OtpPurpose;
import com.halo.ecommerce.Repository.OtpChallengeRepository;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;

import java.lang.reflect.Field;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OtpChallengePersistenceTest {

    @Test
    void challengeIsIndependentOfRequestDtoAndStoresOnlyDigestAndLifecycleState() throws Exception {
        assertEquals(Object.class, OtpChallenge.class.getSuperclass());
        assertNotNull(OtpChallenge.class.getAnnotation(Entity.class));
        assertFalse(Arrays.stream(OtpChallenge.class.getDeclaredFields())
                .anyMatch(field -> field.getName().equals("otp")));

        assertFieldColumn("otpDigest", "otp_digest", 64);
        assertFieldColumn("email", "email", 320);
        assertFieldColumn("createdAt", "created_at", -1);
        assertFieldColumn("expiresAt", "expires_at", -1);
        assertFieldColumn("consumedAt", "consumed_at", -1);
        assertFieldColumn("resendWindowStartedAt", "resend_window_started_at", -1);
        assertFieldColumn("lastSentAt", "last_sent_at", -1);
        assertField("failedAttempts");
        assertField("resendCount");
        assertField("purpose");
    }

    @Test
    void challengeHasOneCurrentRowPerEmailAndPurposeAndExpiryIndex() {
        Table table = OtpChallenge.class.getAnnotation(Table.class);
        assertEquals("otp_challenge", table.name());
        assertTrue(Arrays.stream(table.uniqueConstraints())
                .map(UniqueConstraint::columnNames)
                .anyMatch(columns -> Arrays.equals(columns, new String[]{"email", "purpose"})));
        assertTrue(Arrays.stream(table.indexes())
                .map(Index::columnList)
                .anyMatch(columns -> columns.equals("expires_at")));
        assertTrue(Arrays.asList(OtpPurpose.values()).contains(OtpPurpose.CUSTOMER_LOGIN));
        assertTrue(Arrays.asList(OtpPurpose.values()).contains(OtpPurpose.SELLER_EMAIL_VERIFICATION));
    }

    @Test
    void repositoryExposesLockedReadAndConditionalAtomicUpdates() throws Exception {
        var lockedRead = OtpChallengeRepository.class.getMethod("findByEmailAndPurpose", String.class, OtpPurpose.class);
        assertNotNull(lockedRead.getAnnotation(Lock.class));

        assertConditionalUpdate("incrementFailedAttemptsIfActive", "failedAttempts < :maxAttempts");
        assertConditionalUpdate("consumeIfActive", "c.id = :id");
        assertConditionalUpdate("consumeIfActive", "c.consumedAt is null");
    }

    private static void assertConditionalUpdate(String methodName, String expectedClause) throws Exception {
        var method = Arrays.stream(OtpChallengeRepository.class.getMethods())
                .filter(candidate -> candidate.getName().equals(methodName))
                .findFirst()
                .orElseThrow();
        assertNotNull(method.getAnnotation(Modifying.class));
        Query query = method.getAnnotation(Query.class);
        assertNotNull(query);
        assertTrue(query.value().contains(expectedClause), query.value());
        assertTrue(query.value().contains("c.consumedAt is null"), query.value());
        assertTrue(query.value().contains("c.expiresAt > :now"), query.value());
    }

    private static void assertFieldColumn(String fieldName, String columnName, int expectedLength) throws Exception {
        Field field = OtpChallenge.class.getDeclaredField(fieldName);
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, fieldName);
        assertEquals(columnName, column.name().isBlank() ? fieldName : column.name());
        if (expectedLength >= 0) {
            assertEquals(expectedLength, column.length());
        }
    }

    private static void assertField(String fieldName) throws Exception {
        assertNotNull(OtpChallenge.class.getDeclaredField(fieldName));
    }
}

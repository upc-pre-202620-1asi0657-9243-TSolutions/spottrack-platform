package com.spottrack.platform.iam.interfaces.rest.resources;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChangePasswordResourceTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    private static Set<String> invalidFields(ChangePasswordResource resource) {
        return validator.validate(resource).stream()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .collect(Collectors.toSet());
    }

    @Test
    void acceptsAValidPayload() {
        assertTrue(validator.validate(new ChangePasswordResource("OldP4ssword!", "N3wP4ssword!")).isEmpty());
    }

    @Test
    void rejectsABlankCurrentPassword() {
        assertEquals(Set.of("currentPassword"), invalidFields(new ChangePasswordResource("", "N3wP4ssword!")));
    }

    @Test
    void rejectsShortAndOverlongNewPasswords() {
        assertEquals(Set.of("newPassword"), invalidFields(new ChangePasswordResource("OldP4ssword!", "abc12")));
        assertEquals(Set.of("newPassword"), invalidFields(new ChangePasswordResource("OldP4ssword!", "x".repeat(73))));
    }

    @Test
    void acceptsExactlyEightCharacters() {
        assertTrue(validator.validate(new ChangePasswordResource("OldP4ssword!", "abcd1234")).isEmpty());
    }
}

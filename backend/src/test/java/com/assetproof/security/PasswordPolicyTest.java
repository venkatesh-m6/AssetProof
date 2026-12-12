package com.assetproof.security;

import com.assetproof.common.ApiException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PasswordPolicyTest {

    @Test
    void acceptsLettersAndDigits() {
        assertDoesNotThrow(() -> PasswordPolicy.validate("Secure123"));
    }

    @Test
    void rejectsWeakPasswords() {
        assertThrows(ApiException.class, () -> PasswordPolicy.validate("short1"));
        assertThrows(ApiException.class, () -> PasswordPolicy.validate("onlyletters"));
        assertThrows(ApiException.class, () -> PasswordPolicy.validate("12345678"));
        assertThrows(ApiException.class, () -> PasswordPolicy.validate(null));
        assertThrows(ApiException.class, () -> PasswordPolicy.validate("a1".repeat(40)));
    }
}

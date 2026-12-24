package com.suaoficina.user;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DataInitializerTest {
    @Test
    void rejectsWeakPasswordOutsideTests() {
        var users = mock(UserRepository.class);
        var encoder = mock(PasswordEncoder.class);
        var initializer = new DataInitializer(users, encoder, new MockEnvironment());
        ReflectionTestUtils.setField(initializer, "adminEmail", "admin@test.com");
        for (String password : new String[]{"123456789", " ".repeat(10), "x".repeat(73), "\u00e9".repeat(37)}) {
            ReflectionTestUtils.setField(initializer, "adminPassword", password);
            assertThatThrownBy(initializer::run).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("ADMIN_PASSWORD");
        }
        verifyNoInteractions(users, encoder);
    }

    @Test
    void permitsLegacyTestPassword() {
        var users = mock(UserRepository.class);
        var encoder = mock(PasswordEncoder.class);
        var environment = new MockEnvironment();
        environment.setActiveProfiles("test");
        var initializer = new DataInitializer(users, encoder, environment);
        ReflectionTestUtils.setField(initializer, "adminEmail", "admin@test.com");
        ReflectionTestUtils.setField(initializer, "adminPassword", "test123");
        when(encoder.encode("test123")).thenReturn("hash");
        initializer.run();
        verify(users).save(any(User.class));
    }
}

package com.iqkv.foundation.gatewayservice.shared.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("RateLimitExceededException Tests")
class RateLimitExceededExceptionTest {

  @Test
  @DisplayName("Should create exception with client ID")
  void shouldCreateExceptionWithClientId() {
    // Arrange
    final var clientId = "client-123";

    // Act
    final var exception = new RateLimitExceededException(clientId);

    // Assert
    assertThat(exception.getMessage()).isEqualTo("Rate limit exceeded for client: client-123");
    assertThat(exception).isInstanceOf(GatewayServiceException.class);
  }

  @Test
  @DisplayName("Should create exception with message and cause")
  void shouldCreateExceptionWithMessageAndCause() {
    // Arrange
    final var message = "Rate limit check failed";
    final var cause = new RuntimeException("Redis connection error");

    // Act
    final var exception = new RateLimitExceededException(message, cause);

    // Assert
    assertThat(exception.getMessage()).isEqualTo(message);
    assertThat(exception.getCause()).isEqualTo(cause);
  }

  @Test
  @DisplayName("Should format message with client ID correctly")
  void shouldFormatMessageWithClientIdCorrectly() {
    // Act
    final var exception = new RateLimitExceededException("user-456");

    // Assert
    assertThat(exception.getMessage()).contains("user-456");
    assertThat(exception.getMessage()).startsWith("Rate limit exceeded for client:");
  }
}

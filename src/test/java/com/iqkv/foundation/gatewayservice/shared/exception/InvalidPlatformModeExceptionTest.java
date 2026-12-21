package com.iqkv.foundation.gatewayservice.shared.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("InvalidPlatformModeException Tests")
class InvalidPlatformModeExceptionTest {

  @Test
  @DisplayName("Should create exception with message")
  void shouldCreateExceptionWithMessage() {
    // Arrange
    final var message = "Platform mode is invalid";

    // Act
    final var exception = new InvalidPlatformModeException(message);

    // Assert
    assertThat(exception.getMessage()).isEqualTo(message);
    assertThat(exception).isInstanceOf(RuntimeException.class);
  }

  @Test
  @DisplayName("Should create exception with message and cause")
  void shouldCreateExceptionWithMessageAndCause() {
    // Arrange
    final var message = "Platform mode configuration error";
    final var cause = new IllegalArgumentException("Invalid mode value");

    // Act
    final var exception = new InvalidPlatformModeException(message, cause);

    // Assert
    assertThat(exception.getMessage()).isEqualTo(message);
    assertThat(exception.getCause()).isEqualTo(cause);
  }

  @Test
  @DisplayName("Should preserve cause chain")
  void shouldPreserveCauseChain() {
    // Arrange
    final var rootCause = new RuntimeException("Root cause");
    final var exception = new InvalidPlatformModeException("Error", rootCause);

    // Assert
    assertThat(exception.getCause()).isEqualTo(rootCause);
    assertThat(exception.getCause().getMessage()).isEqualTo("Root cause");
  }
}

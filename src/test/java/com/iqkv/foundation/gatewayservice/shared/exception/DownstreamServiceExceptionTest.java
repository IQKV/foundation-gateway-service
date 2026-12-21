package com.iqkv.foundation.gatewayservice.shared.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("DownstreamServiceException Tests")
class DownstreamServiceExceptionTest {

  @Test
  @DisplayName("Should create exception with service name")
  void shouldCreateExceptionWithServiceName() {
    // Arrange
    final var serviceName = "iam-service";

    // Act
    final var exception = new DownstreamServiceException(serviceName);

    // Assert
    assertThat(exception.getMessage()).isEqualTo("Downstream service unavailable: iam-service");
    assertThat(exception).isInstanceOf(GatewayServiceException.class);
  }

  @Test
  @DisplayName("Should create exception with message and cause")
  void shouldCreateExceptionWithMessageAndCause() {
    // Arrange
    final var message = "Service connection failed";
    final var cause = new RuntimeException("Connection timeout");

    // Act
    final var exception = new DownstreamServiceException(message, cause);

    // Assert
    assertThat(exception.getMessage()).isEqualTo(message);
    assertThat(exception.getCause()).isEqualTo(cause);
  }

  @Test
  @DisplayName("Should format message with service name correctly")
  void shouldFormatMessageWithServiceNameCorrectly() {
    // Act
    final var exception = new DownstreamServiceException("billing-service");

    // Assert
    assertThat(exception.getMessage()).contains("billing-service");
    assertThat(exception.getMessage()).startsWith("Downstream service unavailable:");
  }
}

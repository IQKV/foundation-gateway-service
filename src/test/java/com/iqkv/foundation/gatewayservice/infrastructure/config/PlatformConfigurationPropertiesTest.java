package com.iqkv.foundation.gatewayservice.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("PlatformConfigurationProperties Tests")
class PlatformConfigurationPropertiesTest {

  @Test
  @DisplayName("Should create properties with MULTI_TENANT mode")
  void shouldCreatePropertiesWithMultiTenantMode() {
    // Arrange & Act
    final var properties = new PlatformConfigurationProperties(RolloutMode.MULTI_TENANT);

    // Assert
    assertThat(properties.rolloutMode()).isEqualTo(RolloutMode.MULTI_TENANT);
  }

  @Test
  @DisplayName("Should create properties with SINGLE_TENANT mode")
  void shouldCreatePropertiesWithSingleTenantMode() {
    // Arrange & Act
    final var properties = new PlatformConfigurationProperties(RolloutMode.SINGLE_TENANT);

    // Assert
    assertThat(properties.rolloutMode()).isEqualTo(RolloutMode.SINGLE_TENANT);
  }

  @Test
  @DisplayName("Should return rollout mode value as string")
  void shouldReturnRolloutModeValueAsString() {
    // Arrange
    final var properties = new PlatformConfigurationProperties(RolloutMode.MULTI_TENANT);

    // Act
    final var modeValue = properties.getRolloutModeValue();

    // Assert
    assertThat(modeValue).isEqualTo("MULTI_TENANT");
  }

  @Test
  @DisplayName("Should support equality comparison")
  void shouldSupportEqualityComparison() {
    // Arrange
    final var properties1 = new PlatformConfigurationProperties(RolloutMode.SINGLE_TENANT);
    final var properties2 = new PlatformConfigurationProperties(RolloutMode.SINGLE_TENANT);
    final var properties3 = new PlatformConfigurationProperties(RolloutMode.MULTI_TENANT);

    // Assert
    assertThat(properties1).isEqualTo(properties2);
    assertThat(properties1).isNotEqualTo(properties3);
  }

  @Test
  @DisplayName("Should generate consistent hashCode")
  void shouldGenerateConsistentHashCode() {
    // Arrange
    final var properties1 = new PlatformConfigurationProperties(RolloutMode.MULTI_TENANT);
    final var properties2 = new PlatformConfigurationProperties(RolloutMode.MULTI_TENANT);

    // Assert
    assertThat(properties1.hashCode()).isEqualTo(properties2.hashCode());
  }

  @Test
  @DisplayName("Should generate meaningful toString")
  void shouldGenerateMeaningfulToString() {
    // Arrange
    final var properties = new PlatformConfigurationProperties(RolloutMode.SINGLE_TENANT);

    // Act
    final var toString = properties.toString();

    // Assert
    assertThat(toString).contains("PlatformConfigurationProperties");
    assertThat(toString).contains("SINGLE_TENANT");
  }
}

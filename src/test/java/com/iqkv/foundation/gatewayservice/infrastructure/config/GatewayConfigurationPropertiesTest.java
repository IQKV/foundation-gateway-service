package com.iqkv.foundation.gatewayservice.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("GatewayConfigurationProperties Tests")
class GatewayConfigurationPropertiesTest {

  @Test
  @DisplayName("Should create properties with default values")
  void shouldCreatePropertiesWithDefaultValues() {
    // Act
    final var properties = new GatewayConfigurationProperties();

    // Assert
    assertThat(properties.getTenancy()).isNotNull();
    assertThat(properties.getIam()).isNotNull();
  }

  @Test
  @DisplayName("Should set and get tenancy properties")
  void shouldSetAndGetTenancyProperties() {
    // Arrange
    final var properties = new GatewayConfigurationProperties();
    final var tenancy = new GatewayConfigurationProperties.Tenancy();

    // Act
    properties.setTenancy(tenancy);

    // Assert
    assertThat(properties.getTenancy()).isEqualTo(tenancy);
  }

  @Test
  @DisplayName("Should set and get IAM properties")
  void shouldSetAndGetIamProperties() {
    // Arrange
    final var properties = new GatewayConfigurationProperties();
    final var iam = new GatewayConfigurationProperties.Iam();
    iam.setServiceUrl("http://iam-service:8080");

    // Act
    properties.setIam(iam);

    // Assert
    assertThat(properties.getIam()).isEqualTo(iam);
    assertThat(properties.getIam().getServiceUrl()).isEqualTo("http://iam-service:8080");
  }

  @DisplayName("IAM Properties Tests")
  static class IamTest {

    @Test
    @DisplayName("Should set and get service URL")
    void shouldSetAndGetServiceUrl() {
      // Arrange
      final var iam = new GatewayConfigurationProperties.Iam();

      // Act
      iam.setServiceUrl("http://custom-iam:9090");

      // Assert
      assertThat(iam.getServiceUrl()).isEqualTo("http://custom-iam:9090");
    }

    @Test
    @DisplayName("Should have default service URL")
    void shouldHaveDefaultServiceUrl() {
      // Act
      final var iam = new GatewayConfigurationProperties.Iam();

      // Assert
      assertThat(iam.getServiceUrl()).isEqualTo("http://foundation-iam-service:8080");
    }
  }
}

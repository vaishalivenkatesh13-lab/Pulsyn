package com.pulsyn.security;

import com.pulsyn.config.PulsynProperties;
import com.pulsyn.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TargetSafetyValidatorTest {

    private TargetSafetyValidator validator;

    @BeforeEach
    void setup() {
        PulsynProperties props = new PulsynProperties();
        props.getSecurity().setAllowPrivateTargets(false);
        validator = new TargetSafetyValidator(props);
    }

    @Test
    void blocksCloudMetadataEndpointsEvenForAgent() {
        assertThatThrownBy(() -> validator.validateTarget("169.254.169.254", 80, "HTTP", "AGENT", "/latest/meta-data"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("metadata");
        assertThatThrownBy(() -> validator.validateTarget("metadata.google.internal", 80, "HTTP", "CLOUD", "/"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void blocksPrivateAndLoopbackTargetsInCloudMode() {
        assertThatThrownBy(() -> validator.validateTarget("127.0.0.1", 8080, "TCP", "CLOUD", null))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> validator.validateTarget("192.168.1.1", 80, "HTTP", "CLOUD", "/"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> validator.validateTarget("10.0.0.1", 443, "TCP", "CLOUD", null))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> validator.validateTarget("localhost", 3306, "TCP", "CLOUD", null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void allowsPrivateGatewayForLocalAgentMode() {
        assertThatNoException().isThrownBy(
                () -> validator.validateTarget("192.168.1.1", 80, "TCP", "AGENT", null)
        );
    }

    @Test
    void allowsPublicTargetInCloudMode() {
        assertThatNoException().isThrownBy(
                () -> validator.validateTarget("1.1.1.1", 443, "TCP", "CLOUD", null)
        );
    }

    @Test
    void rejectsSchemeAndCredentialsInHost() {
        assertThatThrownBy(() -> validator.validateTarget("http://evil.com", 80, "HTTP", "CLOUD", "/"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> validator.validateTarget("user@example.com", 80, "HTTP", "CLOUD", "/"))
                .isInstanceOf(ApiException.class);
    }
}

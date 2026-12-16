package no.nav.oebs.api.config.common.metrics;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ScimObservationConfigTest {

    @ParameterizedTest
    @CsvSource({
            "/scim/v2/Users, /scim/v2/Users",
            "/scim/v2/Users/S123456, /scim/v2/Users",
            "/scim/v2/Groups, /scim/v2/Groups",
            "/scim/v2/Groups/abc-123, /scim/v2/Groups",
            "/scim/v2/Schemas, /scim/v2/**",
            "/scim/v2/UsersX, /scim/v2/**"
    })
    void mapsScimPathsToFixedUris(String requestUri, String expected) {
        assertThat(ScimObservationConfig.scimUri(requestUri)).isEqualTo(expected);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"/api/v1/ping", "/internal/isalive", "/scim/v1/Users", "/scim/v2"})
    void ignoresOtherPaths(String requestUri) {
        assertThat(ScimObservationConfig.scimUri(requestUri)).isNull();
    }
}

package no.nav.oebs.api.config.common.metrics;

import io.micrometer.common.KeyValue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.DefaultServerRequestObservationConvention;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.http.server.observation.ServerRequestObservationConvention;

/**
 * SCIM-endepunktene serveres av Jersey og får ikke path pattern fra Spring MVC.
 * Uten denne konvensjonen får de uri="UNKNOWN" i http_server_requests, og alarmene i navikt/oebs-alerts kan ikke filtrere på SCIM-trafikk.
 */
@Configuration
public class ScimObservationConfig {

    static final String SCIM_PREFIX = "/scim/v2/";
    static final String SCIM_USERS = "/scim/v2/Users";
    static final String SCIM_GROUPS = "/scim/v2/Groups";
    static final String SCIM_OTHER = "/scim/v2/**";

    @Bean
    public ServerRequestObservationConvention scimServerRequestObservationConvention() {
        return new DefaultServerRequestObservationConvention() {
            @Override
            protected KeyValue uri(ServerRequestObservationContext context) {
                if (context.getPathPattern() == null && context.getCarrier() != null) {
                    String scimUri = scimUri(context.getCarrier().getRequestURI());
                    if (scimUri != null) {
                        return KeyValue.of("uri", scimUri);
                    }
                }
                return super.uri(context);
            }
        };
    }

    static String scimUri(String requestUri) {
        if (requestUri == null || !requestUri.startsWith(SCIM_PREFIX)) {
            return null;
        }
        if (matchesResource(requestUri, SCIM_USERS)) {
            return SCIM_USERS;
        }
        if (matchesResource(requestUri, SCIM_GROUPS)) {
            return SCIM_GROUPS;
        }
        return SCIM_OTHER;
    }

    private static boolean matchesResource(String requestUri, String resource) {
        return requestUri.equals(resource) || requestUri.startsWith(resource + "/");
    }
}

package kuznetsov.marketplace.core.keycloak;

import kuznetsov.marketplace.core.exception.ServiceException;
import kuznetsov.marketplace.core.users.service.UserErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.util.List;
import java.util.Map;

@Component
@Slf4j
public class KeycloakAdminClient {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
            new ParameterizedTypeReference<>() {
            };

    private final RestClient restClient;

    @Value("${keycloak.admin.realm}")
    private String realm;

    @Value("${keycloak.admin.client-id}")
    private String clientId;

    @Value("${keycloak.admin.client-secret}")
    private String clientSecret;

    private volatile String cachedToken;
    private volatile long tokenExpiresAtEpochMillis;

    public KeycloakAdminClient(@Value("${keycloak.admin.base-url}") String baseUrl) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
    }

    public void createUserWithRole(String email, String password, String roleName) {
        String token = adminToken();
        Map<String, Object> role = fetchRealmRole(token, roleName);

        String localPart = email.contains("@") ? email.substring(0, email.indexOf('@')) : email;
        Map<String, Object> userRepresentation = Map.of(
                "username", email,
                "email", email,
                "firstName", localPart,
                "lastName", "User",
                "emailVerified", false,
                "enabled", true,
                "requiredActions", List.of("VERIFY_EMAIL"),
                "credentials", List.of(Map.of(
                        "type", "password",
                        "value", password,
                        "temporary", false
                ))
        );

        URI userId;
        try {
            ResponseEntity<Void> created = restClient.post()
                    .uri("/admin/realms/{realm}/users", realm)
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(auth(token))
                    .body(userRepresentation)
                    .retrieve()
                    .toBodilessEntity();
            userId = created.getHeaders().getLocation();
        } catch (HttpClientErrorException.Conflict e) {
            throw new ServiceException(UserErrorCode.USER_ALREADY_EXISTS);
        } catch (RestClientException e) {
            log.error("Keycloak user creation failed for {}", email, e);
            throw new ServiceException(UserErrorCode.KEYCLOAK_REGISTRATION_FAILED);
        }
        if (userId == null) {
            log.error("Keycloak did not return Location header for {}", email);
            throw new ServiceException(UserErrorCode.KEYCLOAK_REGISTRATION_FAILED);
        }
        String path = userId.getPath();
        String createdId = path.substring(path.lastIndexOf('/') + 1);

        try {
            restClient.post()
                    .uri("/admin/realms/{realm}/users/{id}/role-mappings/realm", realm, createdId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(auth(token))
                    .body(List.of(role))
                    .retrieve()
                    .toBodilessEntity();
            restClient.put()
                    .uri("/admin/realms/{realm}/users/{id}/execute-actions-email", realm, createdId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(auth(token))
                    .body(List.of("VERIFY_EMAIL"))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            log.error("Keycloak role mapping / verify-email failed for {}", email, e);
            throw new ServiceException(UserErrorCode.KEYCLOAK_REGISTRATION_FAILED);
        }
    }

    private Map<String, Object> fetchRealmRole(String token, String roleName) {
        try {
            Map<String, Object> role = restClient.get()
                    .uri("/admin/realms/{realm}/roles/{roleName}", realm, roleName)
                    .headers(auth(token))
                    .retrieve()
                    .body(MAP_TYPE);
            if (role == null || role.get("id") == null) {
                log.error("Keycloak realm role {} not found", roleName);
                throw new ServiceException(UserErrorCode.KEYCLOAK_REGISTRATION_FAILED);
            }
            return role;
        } catch (RestClientException e) {
            log.error("Keycloak realm role {} not readable", roleName, e);
            throw new ServiceException(UserErrorCode.KEYCLOAK_REGISTRATION_FAILED);
        }
    }

    private String adminToken() {
        long now = System.currentTimeMillis();
        String token = cachedToken;
        if (token != null && now < tokenExpiresAtEpochMillis) {
            return token;
        }
        synchronized (this) {
            if (cachedToken != null && System.currentTimeMillis() < tokenExpiresAtEpochMillis) {
                return cachedToken;
            }
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials");
            form.add("client_id", clientId);
            form.add("client_secret", clientSecret);
            try {
                Map<String, Object> response = restClient.post()
                        .uri("/realms/{realm}/protocol/openid-connect/token", realm)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .body(form)
                        .retrieve()
                        .body(MAP_TYPE);
                Object accessToken = response == null ? null : response.get("access_token");
                Object expiresIn = response == null ? null : response.get("expires_in");
                if (accessToken == null) {
                    throw new ServiceException(UserErrorCode.KEYCLOAK_REGISTRATION_FAILED);
                }
                long ttlSeconds = expiresIn instanceof Number n ? n.longValue() : 60L;
                cachedToken = accessToken.toString();
                tokenExpiresAtEpochMillis = System.currentTimeMillis() + (ttlSeconds - 30) * 1000;
                return cachedToken;
            } catch (RestClientException e) {
                log.error("Keycloak admin token request failed", e);
                throw new ServiceException(UserErrorCode.KEYCLOAK_REGISTRATION_FAILED);
            }
        }
    }

    private java.util.function.Consumer<HttpHeaders> auth(String token) {
        return headers -> headers.setBearerAuth(token);
    }

}

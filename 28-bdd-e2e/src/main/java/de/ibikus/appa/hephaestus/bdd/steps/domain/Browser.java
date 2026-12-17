package de.ibikus.appa.hephaestus.bdd.steps.domain;

import io.restassured.RestAssured;
import io.restassured.http.Cookie;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A scripted browser for one user: one cookie jar across the gateway and Keycloak (both on localhost, like curl's
 * cookie jar), no automatic redirects — every hop of the login is a step that can be checked.
 */
final class Browser {

    private final Map<String, String> cookies = new LinkedHashMap<>();

    RequestSpecification request() {
        // the URLs come from Location headers and Keycloak's form: already encoded, they must not be encoded twice
        return RestAssured.given()
                .urlEncodingEnabled(false)
                .redirects()
                .follow(false)
                .cookies(cookies);
    }

    Response remember(Response response) {
        for (Cookie cookie : response.getDetailedCookies()) {
            if (cookie.getMaxAge() == 0
                    || cookie.getValue() == null
                    || cookie.getValue().isEmpty()) {
                cookies.remove(cookie.getName());
            } else {
                cookies.put(cookie.getName(), cookie.getValue());
            }
        }
        return response;
    }

    String cookie(String name) {
        return cookies.get(name);
    }
}

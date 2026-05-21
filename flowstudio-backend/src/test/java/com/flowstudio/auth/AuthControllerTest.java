package com.flowstudio.auth;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthControllerTest {

    @Autowired private TestRestTemplate rest;
    @LocalServerPort private int port;

    @Test
    void unauthenticated_request_to_protected_endpoint_returns_401() {
        ResponseEntity<String> r = rest.getForEntity("/api/nodes", String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, r.getStatusCode());
    }

    @Test
    void basic_auth_with_admin_succeeds() {
        ResponseEntity<List> r = rest.withBasicAuth("admin", "admin123")
                .getForEntity("/api/nodes", List.class);
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertNotNull(r.getBody());
    }

    @Test
    void basic_auth_with_user_succeeds() {
        ResponseEntity<List> r = rest.withBasicAuth("user", "user123")
                .getForEntity("/api/nodes", List.class);
        assertEquals(HttpStatus.OK, r.getStatusCode());
    }

    @Test
    void basic_auth_with_wrong_password_returns_401() {
        ResponseEntity<String> r = rest.withBasicAuth("admin", "wrong-password")
                .getForEntity("/api/nodes", String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, r.getStatusCode());
    }

    @Test
    void login_with_valid_credentials_returns_user_info() {
        Map<String, String> body = new HashMap<>();
        body.put("username", "admin");
        body.put("password", "admin123");

        ResponseEntity<Map> r = rest.postForEntity("/api/auth/login", body, Map.class);
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertNotNull(r.getBody());
        assertEquals("admin", r.getBody().get("username"));
        @SuppressWarnings("unchecked")
        List<String> roles = (List<String>) r.getBody().get("roles");
        assertTrue(roles.contains("ADMIN"));
    }

    @Test
    void login_with_bad_credentials_returns_401() throws IOException {
        // RestTemplate (HttpURLConnection) cannot handle 401 on POST with body
        // due to internal retry attempt — go raw for this case. Production
        // browsers/fetch are unaffected.
        int code = rawPostJson("/api/auth/login",
                "{\"username\":\"admin\",\"password\":\"no-way\"}");
        assertEquals(401, code);
    }

    private int rawPostJson(String path, String body) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:" + port + path).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes("UTF-8"));
            }
            return conn.getResponseCode();
        } finally {
            conn.disconnect();
        }
    }

    @Test
    void me_without_auth_returns_401() {
        ResponseEntity<String> r = rest.getForEntity("/api/auth/me", String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, r.getStatusCode());
    }

    @Test
    void me_with_basic_auth_returns_user_info() {
        ResponseEntity<Map> r = rest.withBasicAuth("user", "user123")
                .getForEntity("/api/auth/me", Map.class);
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals("user", r.getBody().get("username"));
        @SuppressWarnings("unchecked")
        List<String> roles = (List<String>) r.getBody().get("roles");
        assertTrue(roles.contains("USER"));
    }

    @Test
    void session_cookie_persists_authentication_across_requests() {
        // Login → keep session cookie → use cookie for next request
        Map<String, String> body = new HashMap<>();
        body.put("username", "user");
        body.put("password", "user123");

        ResponseEntity<Map> loginResp = rest.postForEntity("/api/auth/login", body, Map.class);
        assertEquals(HttpStatus.OK, loginResp.getStatusCode());
        List<String> setCookies = loginResp.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertNotNull(setCookies, "expected Set-Cookie on login");

        StringBuilder cookieHeader = new StringBuilder();
        for (String c : setCookies) {
            if (cookieHeader.length() > 0) cookieHeader.append("; ");
            // take only "key=value" part
            int semi = c.indexOf(';');
            cookieHeader.append(semi >= 0 ? c.substring(0, semi) : c);
        }
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, cookieHeader.toString());

        ResponseEntity<Map> me = rest.exchange(
                "/api/auth/me", HttpMethod.GET, new HttpEntity<>(headers), Map.class);
        assertEquals(HttpStatus.OK, me.getStatusCode());
        assertEquals("user", me.getBody().get("username"));
    }
}

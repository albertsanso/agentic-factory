package dev.asf.platform.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "server.address=127.0.0.1")
@ExtendWith(OutputCaptureExtension.class)
class TokenSecurityTest {

    @LocalServerPort
    int port;

    record Reply(int status, String contentType, String challenge, String body) {}

    private Reply call(HttpMethod method, String path, String token, String body) {
        var request = RestClient.create("http://127.0.0.1:" + port).method(method).uri(path);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        return request.exchange((_, response) -> new Reply(
                response.getStatusCode().value(),
                String.valueOf(response.getHeaders().getContentType()),
                response.getHeaders().getFirst("WWW-Authenticate"),
                new String(response.getBody().readAllBytes())));
    }

    private Reply get(String path, String token) {
        return call(HttpMethod.GET, path, token, null);
    }

    @Test
    void letsAnAllowedCallerThroughWithItsName() {
        assertThat(get("/things/1", "reader")).satisfies(reply -> {
            assertThat(reply.status()).isEqualTo(200);
            assertThat(reply.body()).isEqualTo("ann");
        });
        assertThat(call(HttpMethod.POST, "/things", "writer", "{\"name\":\"a\"}").status())
                .isEqualTo(200);
    }

    @Test
    void answersAnUnidentifiedCallerWith401() {
        for (var token : new String[] {null, "secret-guess"}) {
            var reply = get("/things/1", token);

            assertThat(reply.status()).isEqualTo(401);
            assertThat(reply.contentType()).startsWith("application/problem+json");
            assertThat(reply.challenge()).isEqualTo("Bearer");
            assertThat(reply.body()).contains("\"status\":401").doesNotContain("secret-guess");
        }
    }

    @Test
    void aCookieIsNoCredentialUnlessTheProcessSaysSo() {
        var status = RestClient.create("http://127.0.0.1:" + port)
                .get()
                .uri("/things/1")
                .header("Cookie", "asf_session=reader")
                .header("X-Asf-Portal", "1")
                .exchange((_, response) -> response.getStatusCode().value());

        assertThat(status).isEqualTo(401);
    }

    @Test
    void answersACallerWithoutTheRightWith403() {
        var reply = call(HttpMethod.POST, "/things", "reader", "{\"name\":\"a\"}");

        assertThat(reply.status()).isEqualTo(403);
        assertThat(reply.contentType()).startsWith("application/problem+json");
        assertThat(reply.body()).contains("\"status\":403");
    }

    @Test
    void refusesAPathWithoutARule() {
        assertThat(get("/unlisted", "writer").status()).isEqualTo(403);
        assertThat(get("/unknown", "writer").status()).isEqualTo(403);
        assertThat(get("/unlisted", null).status()).isEqualTo(401);
    }

    @Test
    void leavesTheErrorsOfTheControllerAsTheyAre() {
        assertThat(get("/things/0", "reader").status()).isEqualTo(404);
        assertThat(get("/things/nan", "reader").status()).isEqualTo(400);
        assertThat(call(HttpMethod.POST, "/things", "writer", "{").status()).isEqualTo(400);
    }

    @Test
    void logsTheCallerOfARefusedCallAndNotTheToken(CapturedOutput output) {
        call(HttpMethod.POST, "/things", "reader", "{\"name\":\"a\"}");
        get("/things/1", "secret-guess");
        get("/things/2", null);

        assertThat(output)
                .contains("Refused POST /things of user ann: it is not allowed to do this")
                .contains("Refused GET /things/1 of an unidentified caller: it is unknown")
                .contains("Refused GET /things/2 of an unidentified caller: it sends no token")
                .doesNotContain("secret-guess", "Bearer reader", "generated security password");
    }
}

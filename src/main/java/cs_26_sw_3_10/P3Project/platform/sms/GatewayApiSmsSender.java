package cs_26_sw_3_10.P3Project.platform.sms;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Sender SMS gennem GatewayAPI (dansk udbyder), med deres Messaging API:
 * POST https://messaging.gatewayapi.eu/mobile/single med headeren "Authorization: Token ...".
 * Den gamle REST-API (/rest/mtsms) er ved at blive udfaset og bruges ikke.
 *
 * Kontoen skal høre til den platform, URL'en peger på: gatewayapi.eu (standard) eller
 * gatewayapi.com. Se GATEWAYAPI_URL i .env.example.
 */
public class GatewayApiSmsSender implements SmsSender {

    private final URI url;
    private final String token;
    private final String sender;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public GatewayApiSmsSender(String url, String token, String sender) {
        this.url = URI.create(url);
        this.token = token;
        this.sender = sender;
    }

    @Override
    public void send(long msisdn, String message, String reference) throws SmsException {
        String body = "{\"sender\":" + json(sender)
            + ",\"message\":" + json(message)
            + ",\"recipient\":" + msisdn
            + ",\"reference\":" + json(reference) + "}";
        HttpRequest request = HttpRequest.newBuilder(url)
            .timeout(Duration.ofSeconds(20))
            .header("Authorization", "Token " + token)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
            .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new SmsException("Kunne ikke nå GatewayAPI: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SmsException("Afbrudt under afsendelse", e);
        }
        // 202 betyder, at GatewayAPI har modtaget SMS'en. Svarets indhold kan gentage nummeret,
        // så det tages ikke med i fejlbeskeden.
        int status = response.statusCode();
        if (status < 200 || status > 299) {
            throw new SmsException("GatewayAPI svarede HTTP " + status + switch (status) {
                case 403 -> " (forkert GATEWAYAPI_TOKEN, eller kontoen hører til den anden platform)";
                case 422 -> " (ugyldigt nummer, afsendernavn eller tekst)";
                default -> "";
            });
        }
    }

    // Laver en JSON-streng med anførselstegn og escaping
    static String json(String text) {
        if (text == null) {
            return "null";
        }
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}

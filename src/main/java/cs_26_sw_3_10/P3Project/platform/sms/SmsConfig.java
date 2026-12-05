package cs_26_sw_3_10.P3Project.platform.sms;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Slår SMS-påmindelser til, når SMS_REMINDERS_ENABLED=true i .env. Ellers sker der ingenting,
 * så en udviklers app mod den fælles database aldrig sender SMS ved et uheld.
 *
 * SMS_PROVIDER vælger, hvordan der sendes:
 * <ul>
 * <li>gatewayapi (standard): rigtige SMS gennem GatewayAPI. Kræver GATEWAYAPI_TOKEN.</li>
 * <li>log: SMS'en skrives kun i loggen (se LogSmsSender).</li>
 * </ul>
 * Mangler noget, stopper appen ved opstart med en forklaring.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "SMS_REMINDERS_ENABLED", havingValue = "true")
public class SmsConfig {

    @Bean
    SmsSender smsSender(@Value("${SMS_PROVIDER:gatewayapi}") String provider,
                        @Value("${GATEWAYAPI_TOKEN:}") String token,
                        @Value("${GATEWAYAPI_URL:https://messaging.gatewayapi.eu/mobile/single}") String url,
                        @Value("${SMS_SENDER:TinasKST}") String sender) {
        switch (provider.trim().toLowerCase()) {
            case "log":
                return new LogSmsSender();
            case "gatewayapi":
                if (token.isBlank()) {
                    throw new IllegalStateException(
                        "SMS_REMINDERS_ENABLED=true kræver GATEWAYAPI_TOKEN i .env (eller SMS_PROVIDER=log)");
                }
                // GatewayAPI tillader højst 11 bogstaver og tal (eller 15 cifre) som afsender
                if (!sender.matches("[A-Za-z0-9]{3,11}|[0-9]{3,15}")) {
                    throw new IllegalStateException("SMS_SENDER skal være 3-11 bogstaver og tal (eller op til 15 cifre)");
                }
                return new GatewayApiSmsSender(url.trim(), token.trim(), sender);
            default:
                throw new IllegalStateException("SMS_PROVIDER skal være gatewayapi eller log");
        }
    }
}

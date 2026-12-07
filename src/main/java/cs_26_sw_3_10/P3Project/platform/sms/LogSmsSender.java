package cs_26_sw_3_10.P3Project.platform.sms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sender ingen SMS, men skriver den i loggen. Bruges med SMS_PROVIDER=log til at afprøve
 * påmindelserne uden en GatewayAPI-konto.
 *
 * Påmindelsen tæller stadig som sendt i databasen. Brug den derfor ikke mod en database med
 * rigtige aftaler, for så får patienterne aldrig den rigtige SMS.
 */
public class LogSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(LogSmsSender.class);

    @Override
    public void send(long msisdn, String message, String reference) {
        log.info("SMS (ikke sendt, SMS_PROVIDER=log) til {}: {}", SmsSender.masked(msisdn), message);
    }
}

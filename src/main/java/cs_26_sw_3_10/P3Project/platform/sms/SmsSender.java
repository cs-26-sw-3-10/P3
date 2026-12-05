package cs_26_sw_3_10.P3Project.platform.sms;

/**
 * Sender én SMS. Hvilken udbyder der bruges, vælges i SmsConfig ud fra SMS_PROVIDER i .env.
 */
public interface SmsSender {

    /**
     * @param msisdn    modtagerens nummer med landekode og uden +, fx 4512345678
     * @param message   teksten
     * @param reference vores egen reference (fx aftalens id), som udbyderen sender med tilbage
     * @throws SmsException hvis SMS'en ikke blev modtaget af udbyderen
     */
    void send(long msisdn, String message, String reference) throws SmsException;

    /** Nummeret med alt undtagen de sidste 2 cifre skjult, til logning. */
    static String masked(long msisdn) {
        String s = Long.toString(msisdn);
        return "*".repeat(Math.max(0, s.length() - 2)) + s.substring(Math.max(0, s.length() - 2));
    }
}

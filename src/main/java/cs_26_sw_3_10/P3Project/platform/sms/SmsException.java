package cs_26_sw_3_10.P3Project.platform.sms;

/** SMS'en blev ikke sendt. Beskeden indeholder aldrig telefonnummer eller tekst. */
public class SmsException extends Exception {

    public SmsException(String message) {
        super(message);
    }

    public SmsException(String message, Throwable cause) {
        super(message, cause);
    }
}

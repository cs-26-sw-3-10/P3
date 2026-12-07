package cs_26_sw_3_10.P3Project.platform.sql.data;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Markerer et String-felt i en {@link TableData}-klasse, som SqlHandler krypterer, før det
 * gemmes, og dekrypterer, når det læses. I databasen står værdien som "enc:v1:..." og kan
 * ikke læses uden DATA_ENCRYPTION_KEY fra .env.
 *
 * Databasen kan ikke søge, sortere eller sammenligne i en krypteret kolonne. Brug derfor
 * aldrig en krypteret kolonne i en condition (WHERE eller ORDER BY). Sammenlign i Java
 * efter Select i stedet.
 *
 * Bruges kun til de følsomme felter: CPR, journaltekst og 2FA-hemmeligheder.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface Encrypted {
}

/**
 * Technical platform: login og sikkerhed.
 * <ul>
 * <li>SecurityConfig: hvilke sider kræver login, og hvordan login og 2FA hænger sammen</li>
 * <li>UserService: brugerne i tabellen "Users" (kodeord og 2FA-hemmelighed)</li>
 * <li>TotpService: 2FA-koder og QR-kode til opsætning</li>
 * <li>LoginAttemptService og LoginAttemptFilter: spærring efter for mange forkerte forsøg</li>
 * </ul>
 * Siderne til 2FA ligger i ui.TwoFactorController.
 */
package cs_26_sw_3_10.P3Project.platform.security;

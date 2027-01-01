package tr.revanss;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.security.*;
import java.math.BigInteger;
import java.util.Date;
import javax.security.auth.x500.X500Principal;

/** Keep unrelated APKs in distinct Android signing trust domains. */
final class DeviceKey {

    static KeyStore.PrivateKeyEntry get(String sha) throws Exception {
        final String alias="revanss.local.apk.v1."+sha;
        KeyStore keys=KeyStore.getInstance("AndroidKeyStore");
        keys.load(null);
        if(!keys.containsAlias(alias)) {
            KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA","AndroidKeyStore");
            long now=System.currentTimeMillis();
            generator.initialize(new KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA512)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setCertificateSubject(new X500Principal("CN=Revanss Local Build"))
                .setCertificateSerialNumber(BigInteger.valueOf(now))
                .setCertificateNotBefore(new Date(now-86400000L))
                .setCertificateNotAfter(new Date(now+30L*365*86400000L))
                .build());
            generator.generateKeyPair();
        }
        return (KeyStore.PrivateKeyEntry)keys.getEntry(alias,null);
    }
}
